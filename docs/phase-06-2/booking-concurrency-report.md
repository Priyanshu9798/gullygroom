# Booking integrity

Visits uses transaction-scoped row locks for user and salon. V7 GiST exclusions guard staff, chair and customer overlaps. Existing cases include concurrentCustomers, approvalCancellationRace, resourceExclusions, cancellationAndMove, groupRollback, offlineWalk, holidayRevisionsAreScopedAndProtectReservations, expiryRecoveryAndIsolation and separate policy combinations. The 90 existing operations cases passed. No allocation, time, booking, payment or migration edits.

Additional PG18.7 singleSlotContention (4ae68e2) prepared a single capacity slot and separate customer requests, synchronized callers at a barrier, then asserted one successful hold and one stored visit per run.

|Contenders|Elapsed ms|Winners|Conflicts|
|---:|---:|---:|---:|
|1|167|1|0|
|5|533|1|4|
|10|711|1|9|
|25|1086|1|24|
|50|2238|1|49|

Service-level hold bursts exclude quoting and client transport. Expected conflicts are business outcomes. This does not establish sustained booking throughput, fairness or behavior during failover.
