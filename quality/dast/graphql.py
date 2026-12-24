"""Sends ZAP the queries that the web app sends, so that it attacks them with an ID that exists.

What ZAP makes from the schema alone has invented IDs, which never get further than "that is no ID". scripts/dast.sh
loads this as a hook of zap-api-scan.py. ZAP keeps what it sent, and later changes each value in it.
"""

import json

ID = "11111111-1111-4111-8111-111111111111"

PATIENT = """
  id mrn firstName lastName birthDate deceasedOn closed
  upcomingAppointments { id startsAt reason practitioner { id fullName specialty } }
  timeline { id kind encounterId happenedAt visitType status code text value unit practitioner { id fullName } }
  labValues { labOrderId code display value unit referenceLow referenceHigh flag measuredAt }
  prescriptions { id display dosage refillsLeft supplyUntil }
"""

QUERIES = [
    ("query Record($id: ID!) { patient(id: $id) {%s} }" % PATIENT, {"id": ID}),
    ("query Names($ids: [ID!]!) { patients(ids: $ids) { id firstName lastName } }", {"ids": [ID]}),
    ("query Me { me { patient { id } practitioner { id fullName } } }", {}),
    (
        "query Find($category: ConceptCategory!, $text: String!) "
        "{ concepts(category: $category, text: $text) { code display } }",
        {"category": "DIAGNOSIS", "text": "pain"},
    ),
]


def zap_started(zap, target):
    host = target.split("/")[2]
    for query, variables in QUERIES:
        body = json.dumps({"query": query, "variables": variables})
        answer = zap.core.send_request(
            f"POST {target} HTTP/1.1\r\nHost: {host}\r\nContent-Type: application/json\r\n"
            f"Content-Length: {len(body)}\r\n\r\n{body}"
        )
        # A query that is refused as a whole tests nothing. A part that isn't for this login is fine
        if not isinstance(answer, list) or '"data"' not in answer[0].get("responseBody", ""):
            raise SystemExit(f"graphql.py: this query has no answer: {query.split('{')[0]} {answer}"[:500])
    return zap, target
