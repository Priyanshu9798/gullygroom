# Mobile performance audit

Same Windows machine, headless Edge, Lighthouse 12.8.2 mobile performance defaults, three cold runs per production homepage build. A loopback server gzips JS, HTML and CSS. It returns a fixed list of three salons, 401 for other API paths and blocks external fonts. Totals include loopback requests only. All builds use the same /api/v1 HTTP configuration. Server latency, live signed transformations, cache propagation, web fonts and real device behavior remain unmeasured.

## Local lab results

| Metric | f945672 | Responsive build db6938e |
|---|---:|---:|
| Performance scores | 74, 74, 75 | 90, 93, 91 |
| LCP ms | 6225, 6309, 6158 | 2736, 2742, 2805 |
| CLS each run | 0 | 0 |
| Requests | 7 | 9 |
| Hero image bytes transferred | 777201 | 43110 |
| JS bytes transferred | 198142 | 197842 |
| Total transferred bytes | 1012013 | 277718 |
| JS bytes across all chunks, raw | 1145873 | 1177772 |
| JS chunks | 9 | 16 |

The measured homepage downloaded one image in each run, with no duplicate hero fetch. Image traffic fell 94.5% and total transfer fell 72.6%. Median LCP improved 56% but initially missed 2500 ms. CLS meets 0.1 and median score exceeds 90. Initial JS transfer barely changed. The new functionality increased aggregate JS by 31899 bytes. Splitting increased request count. The largest entry grew from 430610 to 492373 bytes as chunk boundaries moved. The old owner chunk was 427497 bytes. Recharts now loads in a separate 381671-byte chart chunk. Booking wizard, confirmation, visits and notifications are deferred. The app still uses the chart dependency.

## Images

The four prior JPEGs weighed 901000, 911821, 734614 and 777048 bytes for gents, ladies, unisex and hero. Their 12 WebP replacements total 522298 bytes across all widths. Original tracked design assets remain outside the production bundle. Sharp 0.34.5 resized without enlargement, effort 6, quality 76 at 320 and 640, 78 at 1024 and 1376. Widths 320/640/1024 cover presets. The hero uses 640/1024/1376. Thumbnail sizes are 10–17 kB and cards 26–47 kB. Some are smaller than the indicative range. Check quality on actual screens. No live upload compression results are claimed.

OptimizedImage declares dimensions, responsive candidates, priority and a fallback. Gallery delivery is incremental. Media panels fetch on demand. Static images and signed public renditions use stable paths. Private avatar data is discarded on unmount. No service worker or Worker cache policy change is included.

## Reproduction

Copy [the benchmark](phase-05-15-lighthouse.mjs) to an isolated directory, install lighthouse@12.8.2 and chrome-launcher@1.2.3 there and run node phase-05-15-lighthouse.mjs with the absolute dist directory as the sole argument. Use the same installed Edge executable and network restrictions on both builds. Keep port 4179 free. Build each revision per the combined plan in its own checkout.

Two extra homepage-only preload experiments were discarded. Before viewport parsing the browser chose 1376 px and median LCP rose to 3063 ms. After viewport parsing it chose 1024 px and median LCP was 2888 ms. The release keeps the faster eager, high-priority responsive image without injected inline scripts.
