import { Link } from "react-router-dom";
import { ArrowRight } from "lucide-react";
import { images, variants } from "@/features/media/presets";
import OptimizedImage from "@/features/media/OptimizedImage";

function ScissorsArtwork() {
  return (
    <svg className="home-art-scissors" viewBox="0 0 200 200" fill="none" aria-hidden="true">
      <circle cx="100" cy="102" r="78" stroke="currentColor" opacity=".25" />
      <g
        className="home-scissor-blade home-scissor-upper"
        stroke="currentColor"
        strokeWidth="5"
        strokeLinecap="round"
      >
        <path d="M97 99 165 43" />
        <circle cx="65" cy="130" r="20" />
      </g>
      <g
        className="home-scissor-blade home-scissor-lower"
        stroke="currentColor"
        strokeWidth="5"
        strokeLinecap="round"
      >
        <path d="M97 99 170 151" />
        <circle cx="65" cy="69" r="20" />
      </g>
      <circle cx="97" cy="99" r="7" fill="currentColor" />
    </svg>
  );
}

export function PhotoEditorial() {
  return (
    <section className="home-photo-editorial" aria-labelledby="home-photo-title">
      <div className="container-page home-photo-layout">
        <div className="home-photo-frame">
          <OptimizedImage
            sources={variants.gents}
            sizes="(max-width: 768px) 100vw, 50vw"
            src={images.gents}
            width={1024}
            height={683}
            alt="Grooming salon interior used as editorial imagery"
            loading="lazy"
          />
        </div>
        <div className="home-photo-copy">
          <span className="eyebrow">For every occasion</span>
          <h2 id="home-photo-title">Fresh look. Fresh confidence.</h2>
          <p>From your everyday trim to a special occasion, find grooming that fits your life.</p>
          <Link to="/shops">
            Find your salon <ArrowRight size={16} />
          </Link>
        </div>
      </div>
    </section>
  );
}

export function IllustratedEditorial() {
  return (
    <section className="home-illustrated" aria-labelledby="home-illustrated-title">
      <div className="container-page home-illustrated-layout">
        <div>
          <span className="eyebrow">Behind the good looks</span>
          <h2 id="home-illustrated-title">Good grooming is an art.</h2>
          <p>
            Behind every fresh look is someone who cares about their craft. Discover grooming
            professionals in your neighbourhood.
          </p>
          <Link to="/shops">
            Explore salons <ArrowRight size={16} />
          </Link>
        </div>
        <ScissorsArtwork />
      </div>
    </section>
  );
}
