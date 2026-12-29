# BE.6 payment receipt

The receipt is emitted only for a captured `visit_attempts` row; payment ID is the deduplication occurrence. It displays stored captured amount in INR using integer paise, stored payment reference and attempt timestamp, salon, services, appointment and booking reference. The shared `GullyGroomEmailTemplates` provides escaped HTML, a pale-peach detail panel, text alternative and validated HTTPS booking link. No payment method, card, bank account, GST/tax breakdown or PDF is invented. Provider acceptance can still be uncertain after an SMTP timeout.
