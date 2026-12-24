"""Answers what billing-service asks Stripe while scripts/dast.sh attacks it. Nothing leaves the scan's own network."""
import itertools
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

numbers = itertools.count(1)
pages = {}


def new_page(form):
    page_id = f"cs_test_{next(numbers)}"
    pages[page_id] = {
        "id": page_id,
        "object": "checkout.session",
        "client_reference_id": form.get("client_reference_id"),
        "amount_total": int(form.get("line_items[0][price_data][unit_amount]", 0)),
        "currency": form.get("line_items[0][price_data][currency]"),
        "status": "open",
        "payment_status": "unpaid",
        "payment_intent": None,
        "url": f"https://checkout.example/{page_id}",
    }
    return pages[page_id]


class Stripe(BaseHTTPRequestHandler):
    def answer(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        page = pages.get(self.path.rsplit("/", 1)[-1])
        if self.path.startswith("/v1/refunds"):
            self.answer(200, {"object": "list", "url": "/v1/refunds", "has_more": False, "data": []})
        elif page:
            self.answer(200, page)
        else:
            self.answer(404, {"error": {"type": "invalid_request_error", "code": "resource_missing"}})

    def do_POST(self):
        sent = self.rfile.read(int(self.headers.get("Content-Length", 0))).decode()
        form = {name: values[0] for name, values in parse_qs(sent).items()}
        parts = self.path.strip("/").split("/")
        if parts[-1] == "expire" and parts[-2] in pages:
            pages[parts[-2]].update(status="expired", url=None)
            self.answer(200, pages[parts[-2]])
        elif self.path == "/v1/checkout/sessions":
            self.answer(200, new_page(form))
        elif self.path == "/v1/refunds":
            self.answer(200, {"id": f"re_{next(numbers)}", "object": "refund", "status": "succeeded"})
        else:
            self.answer(404, {"error": {"type": "invalid_request_error", "code": "resource_missing"}})


ThreadingHTTPServer(("", 8000), Stripe).serve_forever()
