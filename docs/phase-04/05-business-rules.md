# Business rules

- An offline professional profile has no login. An owner may use self on creation. A person needing account access should accept an invitation instead of first creating an offline profile. Existing account roles are preserved. A current account and case-insensitive display name must each be unique per salon.
- Configure the profile, activate it, enable checks, link an active service and add shifts. A saved bookable preference alone cannot pass an interval check.
- Four numbered positions enforce capacity. Archiving frees the number. Removing or deactivating a barber clears their preference on current chairs. Preferences do not constrain allocation. Time-based downtime expires when the end instant passes.
- Categories are HAIR, BEARD, FACE, KIDS and OTHER. INR uses NUMERIC(12,2) and BigDecimal. Price can be zero. Duration is 5–240 minutes. Cleanup is 0, 5 or 10 minutes. Null price and duration overrides inherit separately. Active links require a current staff and service record. Changing a catalogue price affects future calculations.
- Approved leave and uncancelled chair periods exclude overlaps using GiST. A pending request is informational. Each leave row retains request, final status, timestamps, reviewer and decision note. Final decisions cannot be changed through these endpoints.
