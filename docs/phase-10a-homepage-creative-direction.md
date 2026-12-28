# Phase 10A homepage creative direction for later Phase 10B

**Concept only.** The first viewport must say “find a salon and book” through a usable search and authentic marketplace results. An editorial vintage grooming illustration can support that task. The existing homepage already has search, featured salon filters and public salon cards; preserve actual API data, current search debounce and working links. Owner onboarding remains a separate clear action. Do not invent reviews, salon availability or statistics.

## Two compositions for approval

1. **Editorial chair (recommended pilot):** warm ivory canvas, compact wordmark, clear location/search, restrained terracotta action, one layered vintage chair illustration at the side, then real salon cards and service categories. Botanical line art is a quiet section edge; movement is limited to a small scroll-linked transform if browser measurements permit.
2. **Workshop engraving:** ink-like line art of hands/scissors and grooming tools around a typographic hero, with a static chair image and a stronger photographic salon strip below. This requires more illustration work but less runtime motion.

Both concepts need licensed or owned assets and responsive crops before implementation. Existing salon photos are not substitutes for fictional businesses; public cards must use current API data. Miniature artists or animated scissors are optional detail below the functional hero, and must disappear under reduced motion without changing content order. Footer and service categories should direct people to genuine routes rather than placeholder links.

## Chair implementation comparison

| Approach | Visual quality | Transfer/CPU/GPU | Complexity and fallback |
| --- | --- | --- | --- |
| A: one transparent image plus layered CSS transforms | Good for subtle movement; limited true rotation | Smallest plausible asset/runtime cost, subject to measurement | Lowest; static same image on reduced motion and unsupported devices. Candidate fallback. |
| B: image sequence | Better rotation if art is carefully produced | Multiple frames and decoding can grow transfer and memory | Medium; visibility-gated frame loading and static first frame required. Separate approval. |
| C: 3D/WebGL model | Best interactive rotation potential | Highest likely asset, GPU and compatibility burden | Highest; lazy loading, accessibility and static fallback mandatory. Separate approval and evidence. |

The approved next step is a **3D/WebGL assessment first**, before choosing any chair implementation. Assess a model's provenance and license, optimization and transfer size, renderer and dependency cost, GPU/memory load, mobile and unsupported-device behavior, interaction accessibility, reduced-motion/static fallback, and impact on the functional search hero. Compare with the CSS and image-sequence candidates under the same browser conditions when profiling is available. Browser profiling remains blocked, so runtime conclusions cannot yet be made.

No asset was downloaded or generated and no model was installed. The assessment does not authorize a 3D dependency, asset purchase or production chair implementation; select the approach after the evidence and a separate decision.

## Phase 10A.1 scroll story and feasibility result

The [four-approach assessment](phase-10a-3d-webgl-feasibility.md) recommends a functional static hero with a **conditional** lazy 3D enhancement, subject to asset and browser evidence. The story begins with a premium chair visual beside a working salon search; category tiles introduce grooming choices below the first viewport. A barber illustration can move hands and scissors independently in a later section, followed by restrained botanical growth at section edges and small grooming-tool motifs. Miniature artists may interact with a typographic brand moment below the discovery entry point. Real API-backed salon cards then carry the decision task, followed by a distinct owner onboarding action and a professional footer. Decorative motion never blocks scrolling, search, cards or booking. Reduced-motion and low-power paths show the same content and links statically. This is a storyboard, not an approved asset list or an implemented interaction.
