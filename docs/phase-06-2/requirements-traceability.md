# Requirements and evidence map

|Phase and module|Requirement and implementation|Evidence or acceptance criterion|Status and action|
|---|---|---|---|
|01 foundation|Boot profile and Flyway startup, PostgresIntegrationTest|Fresh and populated upgrades validate history|Prior PG17/18 pass, recheck build|
|02 identity|SecurityConfig, JwtUserStatusConverter, RedisRateLimiter|AuthIntegrationTest and JwtAndRateLimitIntegrationTest must deny invalid sessions|Prior pass, verify security regressions|
|03 shops|ShopPublicService projects active salons and public location|directoryCoverAndPagination must cover both query paths|P2 D01 expand test|
|03 documents|ShopDocument and repository only|Owner and tenant isolation, private no-store delivery|Unverified D04, confirm contract|
|04 operations|TeamService, ChairService, ScheduleService, AssignmentService|OperationsTest and OnboardingBrowserTest must prevent incompatible changes and reach first booking|Prior suite evidence, recheck|
|05 bookings|Allocation, Visits, VisitActions, VisitExpiry|concurrentCustomers, reassignmentDoesNotGrantPreviousStaffAccess, BookingBrowserTest|Prior pass, recheck PostgreSQL|
|05 offline|walkQueue.js and WalkIn.jsx|walkQueue.test.js checks isolation and replay|Draft-only contract retained|
|05 media|MediaLibrary, CloudinaryMedia, PhotoDecoder, OptimizedImage|Private avatar excluded, signed sources and bounded fallback|D02, D03 repair, provider gate open|
|06 reputation|ReviewService, ReviewDiscussion, Retention|reviewSameOwnerReportAndReply, reviewFinalizationHoldsBudgetAcrossExpiry|Prior pass, rerun|
|06 discovery|Favourites, SavedList, Reputation|favourites.test.jsx, reputation.test.jsx and operations cases|Prior pass, recheck|
