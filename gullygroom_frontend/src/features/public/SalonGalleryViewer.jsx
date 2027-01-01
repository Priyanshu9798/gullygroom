import { useState } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTitle } from "@/components/ui/dialog";
import OptimizedImage from "@/features/media/OptimizedImage";

export function SalonGalleryViewer({ photos, open, setOpen, index, setIndex }) {
  const [touchStart, setTouchStart] = useState(null);
  if (!photos.length) return null;
  const currentIndex = index % photos.length;
  const advance = (delta) =>
    setIndex((current) => (current + delta + photos.length) % photos.length);
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogContent
        className="salon-gallery-dialog"
        onKeyDown={(event) => {
          if (event.key === "ArrowRight") {
            event.preventDefault();
            advance(1);
          }
          if (event.key === "ArrowLeft") {
            event.preventDefault();
            advance(-1);
          }
        }}
      >
        <DialogTitle>Salon photos</DialogTitle>
        <div
          className="salon-gallery-frame"
          onTouchStart={(event) => setTouchStart(event.touches[0]?.clientX ?? null)}
          onTouchEnd={(event) => {
            if (touchStart == null) return;
            const distance = event.changedTouches[0]?.clientX - touchStart;
            if (Math.abs(distance) > 50) advance(distance < 0 ? 1 : -1);
            setTouchStart(null);
          }}
        >
          <OptimizedImage
            sources={photos[currentIndex].sources}
            delivery={photos[currentIndex].delivery}
            alt={`Salon photo ${currentIndex + 1} of ${photos.length}`}
            className="salon-gallery-image"
            sizes="100vw"
            priority
          />
        </div>
        <div className="salon-gallery-controls">
          <Button
            type="button"
            variant="outline"
            size="icon"
            onClick={() => advance(-1)}
            aria-label="Previous photo"
            disabled={photos.length < 2}
          >
            <ChevronLeft />
          </Button>
          <span aria-live="polite">
            {currentIndex + 1} of {photos.length}
          </span>
          <Button
            type="button"
            variant="outline"
            size="icon"
            onClick={() => advance(1)}
            aria-label="Next photo"
            disabled={photos.length < 2}
          >
            <ChevronRight />
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
