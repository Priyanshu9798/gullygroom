# Homepage editorial asset status and motion plan

## Image status

The current homepage image files (`hero`, `gents`, `ladies`, and `unisex`, including their WebP derivatives) do not have a source or license record in this worktree. The homepage now labels these images as **Editorial image placeholder** / **Placeholder image**. They must be replaced or cleared with documented usage rights before production release. No third-party photo has been added in this change.

The inline haircut and miniature-barber SVGs are original project artwork authored in the frontend source. They do not depend on an external image or model asset.

## Storytelling sequence

1. Keep the static barber illustration visible as the baseline and fallback.
2. As the illustration enters the viewport, animate the illustrated shears through one restrained open-close cycle using native CSS scroll-driven animation where supported.
3. Let the three small barbers above the wordmark make a restrained shearing gesture as that section crosses the viewport.
4. Keep the hero chair model optional. It stays out of this story sequence and remains gated by the existing environment flag.

## Accessibility and performance

- The new barber artwork is decorative and hidden from assistive technology; adjacent headings and copy carry the meaning.
- Scroll motion is progressive enhancement under `@supports (animation-timeline: view())` and `prefers-reduced-motion: no-preference`.
- Browsers without scroll-driven animations retain the complete still artwork.
- Reduced-motion users see the still illustration and no hover zoom animation.
- The implementation uses CSS and inline SVG only, with no animation library, video, continuous JavaScript scroll handler, or additional download.

## Next asset batch

Commission or generate original editorial salon photography for the hero and each service family. Record creator/source, license, permitted use, attribution requirement, and derivative status beside the final assets. Replace the repeated placeholder imagery with service-specific crops and remove the placeholder labels only after that record is complete.
