package com.yahyaelomari.healthpack.billing.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * Answers the few requests that we send to Stripe, over real HTTP, so that the tests use Stripe's own library. It behaves
 * as Stripe's documentation says: a key it knows gets the first answer again, also when that was an error of Stripe's
 * own, only an open page can be closed, and no money goes back twice.
 */
public final class FakeStripe {

    /** In cents. */
    private static final long SMALLEST_PAYMENT = 50;

    /** One request as it arrived. */
    public record Request(String method, String path, String key, Map<String, String> form) {}

    private record Answer(int status, Map<String, Object> body) {}

    private final JsonMapper json = JsonMapper.shared();
    private final HttpServer server;
    private final List<Request> requests = new ArrayList<>();
    private final Map<String, Answer> answersByKey = new HashMap<>();
    private final Map<String, Map<String, Object>> pages = new HashMap<>();
    private final List<Map<String, Object>> refunds = new ArrayList<>();

    private int errorStatus;
    private boolean breaksAfterwards;
    private Runnable meanwhile;
    private boolean losesNextAnswer;
    private boolean paidWhileClosing;
    private boolean refundedWhileLooking;
    private String refundStatus;

    public FakeStripe() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::handle);
        server.start();
        reset();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** Forgets everything, and works again. */
    public synchronized void reset() {
        requests.clear();
        answersByKey.clear();
        pages.clear();
        refunds.clear();
        errorStatus = 0;
        breaksAfterwards = false;
        meanwhile = () -> {};
        losesNextAnswer = false;
        paidWhileClosing = false;
        refundedWhileLooking = false;
        refundStatus = "succeeded";
    }

    /** From now on every request gets this error. */
    public synchronized void answersOnly(int status) {
        errorStatus = status;
    }

    public synchronized void worksAgain() {
        errorStatus = 0;
    }

    /** Does what the next request asks for, but the connection breaks before the answer. */
    public synchronized void losesTheNextAnswer() {
        losesNextAnswer = true;
    }

    /** Does what the next request with a key asks for, but answers with an error, and keeps to that. */
    public synchronized void breaksAfterTheNextRequest() {
        breaksAfterwards = true;
    }

    /** Something else happens while the answer to the next request is on its way. */
    public synchronized void beforeTheNextAnswer(Runnable event) {
        meanwhile = event;
    }

    /** Somebody sends the money back by hand between our look at the refunds and our own one. */
    public synchronized void somebodyRefundsWhileWeLook() {
        refundedWhileLooking = true;
    }

    /** Somebody pays between our look at the page and our request to close it. */
    public synchronized void somebodyPaysWhileWeClose() {
        paidWhileClosing = true;
    }

    /** @param status succeeded, pending or failed */
    public synchronized void refundsAre(String status) {
        refundStatus = status;
        refunds.forEach(refund -> refund.put("status", status));
    }

    /** Stripe forgets the keys after a day. */
    public synchronized void forgetsTheKeys() {
        answersByKey.clear();
    }

    /** The patient pays. @return false if the page is closed */
    public synchronized boolean pay(String page) {
        Map<String, Object> session = pages.get(page);
        if (!"open".equals(session.get("status"))) {
            return false;
        }
        session.put("status", "complete");
        session.put("payment_status", "paid");
        session.put("payment_intent", "pi_" + page);
        session.put("url", null);
        return true;
    }

    /** Changes something that Stripe says about a page. */
    public synchronized void change(String page, String field, Object value) {
        pages.get(page).put(field, value);
    }

    public synchronized Object of(String page, String field) {
        return pages.get(page).get(field);
    }

    /** The IDs of all pages. */
    public synchronized List<String> pages() {
        return pages.keySet().stream().sorted().toList();
    }

    public synchronized int refunds() {
        return refunds.size();
    }

    public synchronized List<Request> requests() {
        return List.copyOf(requests);
    }

    /** What Stripe would send us about this page, as it is now. */
    public synchronized String event(String id, String type, String page) {
        Map<String, Object> event = new HashMap<>(Map.of(
                "id", id, "object", "event", "type", type, "api_version", "2024-06-20", "created", 1_700_000_000));
        event.put("data", Map.of("object", pages.get(page)));
        return json.writeValueAsString(event);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Request request = new Request(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Idempotency-Key"),
                    decoded(
                            "GET".equals(exchange.getRequestMethod())
                                    ? exchange.getRequestURI().getRawQuery()
                                    : form));
            Answer answer = answerTo(request);
            whatHappensMeanwhile().run();
            if (answer == null) {
                return; // closes the connection without an answer
            }
            byte[] body = json.writeValueAsBytes(answer.body());
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (answer.status() >= 500) {
                exchange.getResponseHeaders().add("Stripe-Should-Retry", "false"); // the tests don't want to wait
            }
            exchange.sendResponseHeaders(answer.status(), body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private synchronized Runnable whatHappensMeanwhile() {
        Runnable event = meanwhile;
        meanwhile = () -> {};
        return event;
    }

    private synchronized Answer answerTo(Request request) {
        requests.add(request);
        if (errorStatus != 0) {
            // Too many requests or a wrong key come before the work, and Stripe forgets them. Its own errors it keeps
            if (errorStatus >= 500 && request.key() != null) {
                answersByKey.putIfAbsent(request.key(), error(errorStatus));
            }
            return error(errorStatus);
        }
        Answer answer = request.key() == null ? work(request) : answersByKey.get(request.key());
        if (answer == null) {
            answer = work(request);
            if (breaksAfterwards) {
                breaksAfterwards = false;
                answer = error(500);
            }
            // A copy, as it is now: the same key gets the first answer, also when the page has changed since
            answersByKey.put(request.key(), new Answer(answer.status(), new HashMap<>(answer.body())));
        }
        if (losesNextAnswer) {
            losesNextAnswer = false;
            return null;
        }
        return answer;
    }

    private Answer work(Request request) {
        String[] path = request.path().split("/");
        if (request.path().equals("/v1/refunds")) {
            return "GET".equals(request.method()) ? refundsOf(request) : refund(request);
        }
        if ("POST".equals(request.method()) && path.length == 4) {
            return open(request.form());
        }
        Map<String, Object> page = pages.get(path[4]);
        if (page == null) {
            return error(404);
        }
        return path.length == 6 ? close(path[4], page) : new Answer(200, page);
    }

    private Answer open(Map<String, String> form) {
        long amount = Long.parseLong(form.get("line_items[0][price_data][unit_amount]"));
        if (amount < SMALLEST_PAYMENT) {
            return error(400, "amount_too_small");
        }
        String id = "cs_test_" + (pages.size() + 1);
        Map<String, Object> page = new HashMap<>();
        page.put("id", id);
        page.put("object", "checkout.session");
        page.put("client_reference_id", form.get("client_reference_id"));
        page.put("amount_total", amount);
        page.put("currency", form.get("line_items[0][price_data][currency]"));
        page.put("status", "open");
        page.put("payment_status", "unpaid");
        page.put("payment_intent", null);
        page.put("url", "https://checkout.example/" + id);
        pages.put(id, page);
        return new Answer(200, page);
    }

    private Answer close(String id, Map<String, Object> page) {
        if (paidWhileClosing) {
            pay(id);
        }
        if (!"open".equals(page.get("status"))) {
            return error(400);
        }
        page.put("status", "expired");
        page.put("url", null);
        return new Answer(200, page);
    }

    private Answer refund(Request request) {
        String money = request.form().get("payment_intent");
        if (refundedWhileLooking) {
            refundedWhileLooking = false;
            sendBack(money);
        }
        if ("pi_disputed".equals(money)) {
            return error(400, "charge_disputed");
        }
        if (refunds.stream().anyMatch(refund -> money.equals(refund.get("payment_intent")))) {
            return error(400, "charge_already_refunded");
        }
        return new Answer(200, sendBack(money));
    }

    private Map<String, Object> sendBack(String money) {
        Map<String, Object> refund =
                new HashMap<>(Map.of("id", "re_" + (refunds.size() + 1), "object", "refund", "payment_intent", money));
        refund.put("status", refundStatus);
        refunds.add(refund);
        return refund;
    }

    private Answer refundsOf(Request request) {
        List<Map<String, Object>> found = refunds.stream()
                .filter(refund ->
                        refund.get("payment_intent").equals(request.form().get("payment_intent")))
                .toList();
        return new Answer(200, Map.of("object", "list", "url", "/v1/refunds", "has_more", false, "data", found));
    }

    private static Answer error(int status) {
        return error(status, "invented");
    }

    private static Answer error(int status, String code) {
        String type = status < 500 ? "invalid_request_error" : "api_error";
        return new Answer(status, Map.of("error", Map.of("type", type, "code", code, "message", "invented")));
    }

    private static Map<String, String> decoded(String form) {
        if (form == null || form.isEmpty()) {
            return Map.of();
        }
        return Arrays.stream(form.split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(pair -> decode(pair[0]), pair -> decode(pair[1])));
    }

    private static String decode(String text) {
        return URLDecoder.decode(text, StandardCharsets.UTF_8);
    }
}
