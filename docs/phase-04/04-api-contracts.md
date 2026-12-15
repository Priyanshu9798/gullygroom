# API contracts

Base /api/v1. Owner operations are nested below /owner/shops/{shopId}. Staff membership is determined from the verified account. Public routes use the existing shop slug. JSON writes use the existing CSRF and JWT client. Use the current version on edits and refresh after conflicts. Responses use projections without password hashes, private invitation tokens or JPA entities. See the integration guide for payloads.
