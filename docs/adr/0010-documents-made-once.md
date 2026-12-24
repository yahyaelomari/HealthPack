# 10. A document is made once, however often it is asked for

**Context.** Services ask for a PDF with a command on RabbitMQ. RabbitMQ delivers a command at least once, so sometimes twice, and several copies of document-service work at the same time. A patient must not find two confirmations of one appointment. Making a PDF also depends on patient-service and on the object storage, and either can be down.

**Decision.** Each command has a key. The database allows one job per key and one document per job. The file goes to object storage first, under a name that contains its own fingerprint, and the row in the database makes it count. Whoever comes second finds the row, and every file of that job without a row is removed.

A command that fails moves to a waiting queue for 1 minute, then 10 minutes, then an hour. RabbitMQ puts it back when the time is up. After the fourth failure, or at once when trying again can't help, it goes to `pdf.render.dead` and the job is marked as failed.

**Consequences.**
- More copies of the service make more documents at the same time. No lock is needed.
- Waiting costs no thread and survives a restart, unlike a retry inside the service.
- Work can be done twice in a rare case, but only one result is kept.
- An administrator sees failed jobs at `GET /api/v1/documents/jobs?status=FAILED`. Moving the command from `pdf.render.dead` back to `pdf.render` gives it one more try.
- The command holds the patient's ID and not the name. The name is looked up when the PDF is made and is then part of the file for good, as on paper.
- What the document says travels with the command: the values of a lab report, the drug of a prescription. Asking the sender for them later could give another answer than the one the document is about. So RabbitMQ holds health data for a moment, and `pdf.render.dead` for as long as nobody looks. It names no patient, only an ID, and only administrators of RabbitMQ can read it.
- The storage hands out files itself, through links that work for five minutes. Anyone who has such a link can use it until then.
- The signature shows who issued a PDF and that nobody changed it. It has no timestamp from an outside authority, so it can't prove the date if the clinic's key is ever stolen.
