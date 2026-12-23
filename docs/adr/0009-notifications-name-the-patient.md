# 9. A request to notify someone says who, never where

**Context.** Several services want to tell a patient something. If each put the email address in its message, the address would be stored in every outbox, in RabbitMQ and in notification-service, and a patient who changes it would still get mail at the old one.

**Decision.** The command on the queue `notify.send` holds the patient's ID, a template name and the few values the text needs. notification-service stores it and asks patient-service for the address at the moment it sends. It uses the address and forgets it. It also decides there and then whether to send at all: not after the message has lost its use, not in the patient's quiet hours, not when they switched email off, and never to someone who has died. A critical message skips the preferences.

**Consequences.**
- The address lives in one database. A change counts for the very next message, even one that was already waiting.
- notification-service can't send while patient-service is down. It tries again after 1, 5 and 30 minutes and 2 hours, then marks the message as failed, where an administrator can see it.
- Senders don't know the wording, so a text is changed in one place.
- A crash right after the mail server took an email sends it a second time. Both have the same Message-ID, and many mailboxes show them as one.
- A message to a practitioner works the same way, and scheduling-service has the address.
- Email itself isn't private. The text says when and with whom, never why.
