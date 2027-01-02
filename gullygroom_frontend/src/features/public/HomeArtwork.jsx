import { Link } from "react-router-dom";
import { ArrowRight } from "lucide-react";
import { images, variants } from "@/features/media/presets";
import OptimizedImage from "@/features/media/OptimizedImage";

function ScissorsArtwork() {
  return (
    <svg className="home-art-scissors" viewBox="0 0 460 430" fill="none" aria-hidden="true">
      <circle cx="230" cy="208" r="182" stroke="currentColor" opacity=".2" />
      <path
        d="M70 370c10-82 60-126 123-136l80 15c63 14 102 53 114 121"
        fill="#E85D04"
        stroke="#1C1C1C"
        strokeWidth="5"
      />
      <path
        d="M125 371c7-62 24-99 59-120m124 0c35 21 52 58 59 120"
        stroke="#1C1C1C"
        strokeWidth="5"
      />
      <path d="M179 251 230 305l51-54-17-29h-68z" fill="#F7F2E9" stroke="#1C1C1C" strokeWidth="5" />
      <path
        d="M179 145c-6-54 21-85 67-85 46 0 72 30 66 85l-11 40c-9 38-31 59-56 59-26 0-48-21-57-59z"
        fill="#B97852"
        stroke="#1C1C1C"
        strokeWidth="5"
      />
      <path
        d="M176 146c-11-62 25-96 72-96 50 0 76 38 67 96-22-4-35-17-43-35-28 26-57 33-96 35Z"
        fill="#1C1C1C"
      />
      <path
        d="M213 175h13m40 0h13m-46 32c10 7 21 7 31 0"
        stroke="#1C1C1C"
        strokeWidth="5"
        strokeLinecap="round"
      />
      <path
        d="M149 292 95 225l-27-8m242 75 56-66 28-9"
        stroke="#1C1C1C"
        strokeWidth="22"
        strokeLinecap="round"
      />
      <path
        d="m63 216-15-37m20 38 11-36m312 38 17-37m-16 37-12-38"
        stroke="#B97852"
        strokeWidth="11"
        strokeLinecap="round"
      />
      <g className="home-scissor-upper" stroke="#1C1C1C" strokeWidth="5" strokeLinecap="round">
        <path d="m49 177-24-59" />
        <circle cx="21" cy="110" r="10" />
      </g>
      <g className="home-scissor-lower" stroke="#1C1C1C" strokeWidth="5" strokeLinecap="round">
        <path d="m75 180 26-61" />
        <circle cx="107" cy="109" r="10" />
      </g>
      <path
        d="M392 174v-63m-13 5h26m-26 13h26"
        stroke="#1C1C1C"
        strokeWidth="5"
        strokeLinecap="round"
      />
    </svg>
  );
}

export function MiniBarber({ className }) {
  return (
    <svg className={`home-wordmark-barber ${className}`} viewBox="0 0 72 96" aria-hidden="true">
      <path d="M17 88c1-20 8-31 19-31s18 11 19 31" fill="#1C1C1C" />
      <path d="M25 58 36 70 47 58l-5-8H30z" fill="#F7F2E9" stroke="#1C1C1C" strokeWidth="2" />
      <path
        d="M25 34c-2-14 4-23 12-23s14 9 12 23l-3 12c-2 8-5 11-9 11s-7-3-9-11z"
        fill="#B97852"
        stroke="#1C1C1C"
        strokeWidth="2"
      />
      <path
        d="M24 35c-2-15 5-25 14-25 10 0 15 10 12 23-5-1-8-4-10-8-4 6-9 9-16 10Z"
        fill="#1C1C1C"
      />
      <path
        d="M30 36h3m7 0h3m-10 7c2 2 5 2 7 0"
        stroke="#1C1C1C"
        strokeWidth="2"
        strokeLinecap="round"
      />
      <g
        className="mini-barber-arm"
        stroke="#1C1C1C"
        strokeWidth="4"
        strokeLinecap="round"
        fill="none"
      >
        <path d="m44 61 14-23" />
        <path d="m55 35 7-10m-7 10-8-9" strokeWidth="2" />
        <circle cx="55" cy="35" r="2" fill="#E85D04" />
      </g>
      <path d="m18 62-8-10" stroke="#1C1C1C" strokeWidth="4" strokeLinecap="round" />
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
          <p className="home-image-placeholder-note">Editorial image placeholder</p>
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
