const files = import.meta.glob("../../assets/images/*.webp", { eager: true, import: "default" });
export const variants = {};
for (const [path, url] of Object.entries(files)) {
  const match = path.match(/(hero|gents|ladies|unisex)-(\d+)\.webp$/);
  if (match) (variants[match[1]] ??= {})[match[2]] = url;
}
export const images = Object.fromEntries(
  Object.entries(variants).map(([name, urls]) => [name, urls[640]]),
);
export const shopImages = (shop) =>
  (shop.gallery?.length ? shop.gallery : [shop.image]).map((k) => images[k] ?? k);
export function withGallery(shop) {
  return {
    ...shop,
    gallery: shop.gallery?.length
      ? shop.gallery
      : [shop.image, ...Object.keys(images).filter((k) => k !== shop.image)],
  };
}
