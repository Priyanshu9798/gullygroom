# Scheduling

The salon address supplies the ZoneId with Asia/Kolkata as fallback. Clock supplies the current instant. Weekly records use ISO weekdays 1–7 and local times. Missing weekly days are off. Every dated group replaces that date's entire weekly schedule. Add both shifts and breaks for a one-time exception. OFF suppresses all shifts. An overnight shift is rejected. Closed holidays win over special hours. The availability service also rechecks salon hours so later salon edits take effect.

A schedule PUT locks the salon and advances the staff version before replacing windows in one transaction. Failure rolls back the whole edit. No historical booking records exist. The eligibility reader uses a repeatable-read snapshot. Leave and downtime use timestamptz ranges with inclusive start and exclusive end. Overlap requires existing start before proposed release and existing end after proposed start. Cleanup is included through release. A break starting exactly at release is allowed.

The database is authoritative. There are no Redis resource locks or scheduling caches. The staff directory groups one offer projection by staff rather than issuing requests for each barber. Owner views filter loaded records and paginate cards. No performance claim is made for large tenants.
