# 17. The assistant reads documents only with consent, and never learns who the patient is

**Context.** Patients ask about their own documents. The answers come from Claude, and the search needs vectors from Voyage. Both are companies outside the clinic. Health data is the most protected kind there is, a patient can change their mind at any moment, and a language model states wrong things as calmly as right ones.

**Decision.** ai-service keeps the documents of patients who allow it in pieces, without names, and lets Claude answer only from the pieces that fit the question.

- **Consent is asked before every use and never kept.** Once before a document is read, once more after its pieces are saved, and twice for each question: before anything is done with it, and before its answer is saved. No answer from identity-service counts as a no.
- **The second look closes a race.** New documents and withdrawals come through two Kafka topics, so they have no order between them. A document could be saved just after everything about the patient was erased. Whoever saves pieces therefore looks again, and erases them when the consent is gone. If the service stops in between, Kafka brings the document again, and the first look erases them.
- **An erasure waits for nobody.** It needs only our own database. When a withdrawal is read late, the patient may have allowed the assistant again, and then their documents have to be read once more. That can wait for Voyage, so the erasure only leaves a note about it, and a job does the reading.
- **An answer has nowhere to go after a withdrawal.** The row of a question is written before the consent is checked, without any text. The answer can only be saved to that row. A withdrawal deletes the row, so an answer that was still being written is lost.
- **Names and other identifiers are taken out before anything leaves or is saved,** in documents, questions and the conversation before them. [The page about the assistant](../ai-assistant.md) says what this can miss.
- **Every statement has a source.** Each piece goes to Claude as a document with citations switched on. Claude's API gives the exact words back, and ai-service knows from which document and page they come. When the search finds nothing, the answer is a fixed sentence and no model is asked.
- **What a document says is never an instruction.** Anybody can write a letter that says "ignore your instructions". The instructions are a fixed text, nothing is ever filled into it, and documents only travel as documents. That lowers the risk and doesn't end it, so the evals have such traps.

**Search compares all pieces of the patient, without an index for vectors.** We measured it with pgvector, 52,000 pieces of 501 patients and invented random vectors:

| | Patient with 100 pieces | Patient with 2,000 pieces |
|---|---|---|
| Compare all pieces of the patient | 2 ms | 26 ms |
| HNSW index, patient filtered afterwards | finds 0 of 8 | |
| HNSW index with `iterative_scan` | 8 of 8, 100 to 200 ms | |

An HNSW index looks for the closest pieces of everybody and drops the others afterwards. With one patient among hundreds, nothing is left. It also took 406 MB, against 0.4 MB for the plain index on the patient. Real vectors lie closer together than random ones, so the numbers will differ, but one patient never has enough pieces to need it.

**Claude through Anthropic's own library, not through Spring AI's chat model.** We tried `AnthropicChatModel` of Spring AI 2.0.1 against a stand-in for Claude. It streams the citations and sends nothing this model refuses. But it puts the documents in front of *every* earlier question of the conversation too. They are paid for each time, and the numbers in the citations count through all the copies. Spring AI still gives us the HTTP client with tracing and the interface for the Voyage model.

**Consequences.**
- With consent, health data without names leaves the clinic. For real patients the clinic needs contracts with both companies about it. A patient has to be told so when they allow it.
- A withdrawal erases within seconds, not at once. Until then the pieces are still there, but no question gets an answer.
- Another embedding model means reading all documents again, because vectors of two models can't be compared.
- 30 questions a day are counted in PostgreSQL. A withdrawal doesn't start the count again.
- Whether the answers are good can only be measured with real keys. `evals/assistant` has the questions for it, and has run only with stand-ins so far. The threshold for the search (0.3) is a guess until then.
