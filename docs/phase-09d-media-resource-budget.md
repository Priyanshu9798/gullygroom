# Phase 09D media resource budget (planning model)

## Published provider information versus account facts

Public photo code uses Cloudinary; private verification documents use Zoho Catalyst Stratus ciphertext storage. [Cloudinary's public pricing](https://cloudinary.com/pricing) lists a free plan with **25 monthly credits**. [Its billing guide](https://cloudinary.com/documentation/billing_and_plans) counts transformations, stored bytes and delivered image bandwidth against credits; [its FAQ](https://cloudinary.com/faq) says CDN delivery is included and image delivery is charged by bytes, not per request. [Catalyst's free-tier documentation](https://docs.catalyst.zoho.com/en/deployment-and-billing/billing/free-tier/) describes account-level free usage and possible billing after limits, but this assessment did not establish a Stratus-specific entitlement for this account. Plan terms, regions, request limits and actual usage require authorized account verification before an operational budget. No authenticated dashboard or hosted object was accessed.

## Explicit illustrative assumptions

Five public photos per salon. Original stored image: **1.2 MB** each. A hypothetical additional variant set per photo: **25 KB at 320 px, 55 KB at 640 px and 125 KB at 1280 px**, based on the order of magnitude of local synthetic encodes; combined **205 KB**. This is a storage model, not a proposal to implement a new pipeline. Ten page visits per salon per day, four image downloads per visit, average delivered image **55 KB**, 30-day month. A 50% browser/CDN reuse case halves bytes delivered to the browser in the model; it is not an observed hit rate. No private document bytes or transformation credits are included.

| Salons | Original storage | Extra variants | Combined | Daily image transfer at zero reuse | 30-day transfer at zero reuse | 30-day transfer at modeled 50% reuse |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 100 | 600 MB | 102.5 MB | 702.5 MB | 220 MB | 6.6 GB | 3.3 GB |
| 1,000 | 6 GB | 1.025 GB | 7.025 GB | 2.2 GB | 66 GB | 33 GB |
| 5,000 | 30 GB | 5.125 GB | 35.125 GB | 11 GB | 330 GB | 165 GB |

Math uses decimal MB/GB. The no-reuse case makes 40 image downloads per salon per day: 4,000 / 40,000 / 200,000 daily image requests at 100 / 1,000 / 5,000 salons. Whether these are billable provider requests is **not inferred**. A three-variant production pipeline would create 15 extra objects and up to 15 first-time encodes per salon (1,500 / 15,000 / 75,000 extra objects over those populations), plus provider transformations if generated on demand. Browser cache reuse does not imply equivalent CDN origin or credit savings. Actual customer traffic, original sizes, photo counts, cache reuse and Cloudinary transformation mix are unknown.

## Architecture comparison

| Option | Benefit | Cost and risk | Decision |
| --- | --- | --- | --- |
| A. Existing storage and responsive frontend | Uses current WebP variants and Cloudinary transforms; no new objects or dependency | Browser transfer and CDN behavior still unmeasured | **Recommended now** |
| B. Browser pre-upload optimization | May reduce original upload/storage bytes | Mobile CPU/battery, quality, EXIF/orientation and failure handling; server validation remains mandatory | Requires approval and tests |
| C. Backend variant processing | Predictable variant bytes and widths | Additional objects, CPU/memory, queue and recovery complexity | Requires approval |
| D. Provider-native transformations | Existing source already generates Cloudinary width URLs | Credits, provider latency, cache and account settings unverified | Measure before policy changes |
| E. Dedicated CDN/transformation service | Potential global delivery controls | New provider, cost, keys, operations and recovery boundary | No evidence to justify |

The synthetic 1280 px WebP file was 124 KB versus 204 KB JPEG, but quality settings were not perceptually matched and the local static WebP variants already exist. Thus no production bandwidth saving is booked in this model. Private Stratus ciphertext must be budgeted separately with authorized account metrics; it is not eligible for public image transformation or shared caching.
