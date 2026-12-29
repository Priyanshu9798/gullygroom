# BE.6 recipient policy

Financial booking inbox rows are created only for an active current CUSTOMER of the visit, active current OWNER of its shop, or active ADMIN with an active email allowlist entry and enabled MFA. The booking inbox read query and email policy recheck those facts. STAFF/PREVIOUS/RECEPTION receive no new financial event or amount. Existing operational booking events remain scoped by assignment and membership. Promotional opt-out does not suppress transactional financial events. This is source-only; cross-tenant tests are pending.

Owner payment success email requires the payment to be the booking's recorded payment, avoiding a late-capture salon success claim. Customer receipt may still be sent for a provider-verified late capture and refers to the current appointment status. Administrator email has no privileged action URL; the existing MFA-protected finance route remains the investigation path.
