import { lazy, Suspense, useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ArrowRight, MapPin, Pause, Play } from "lucide-react";
import { SearchBar } from "./catalog";
import { brand, dataMode } from "@/config/brand";
import { images, variants } from "@/features/media/presets";
import OptimizedImage from "@/features/media/OptimizedImage";

const clamp = (value) => Math.max(0, Math.min(1, value));
// The locally evaluated GLB is excluded from Git until distribution rights are established.
const chairModelEnabled = import.meta.env.VITE_ENABLE_CHAIR_GLB === "true";
const HomeChairStage = chairModelEnabled ? lazy(() => import("./HomeChairStage")) : null;

export function CinematicHero() {
  const nav = useNavigate();
  const host = useRef(null);
  const progress = useRef(0);
  const [reduced, setReduced] = useState(
    () => window.matchMedia("(prefers-reduced-motion: reduce)").matches,
  );
  const [paused, setPaused] = useState(false);
  const [area, setArea] = useState("");
  const [service, setService] = useState("");
  const [wide, setWide] = useState(() => window.matchMedia("(min-width: 768px)").matches);
  const [visible, setVisible] = useState(true);
  const [pageVisible, setPageVisible] = useState(() => !document.hidden);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    const motionQuery = window.matchMedia("(prefers-reduced-motion: reduce)");
    const widthQuery = window.matchMedia("(min-width: 768px)");
    const update = () => {
      setReduced(motionQuery.matches);
      setWide(widthQuery.matches);
    };
    motionQuery.addEventListener("change", update);
    widthQuery.addEventListener("change", update);
    return () => {
      motionQuery.removeEventListener("change", update);
      widthQuery.removeEventListener("change", update);
    };
  }, []);
  useEffect(() => {
    if (!window.IntersectionObserver) return undefined;
    const observer = new IntersectionObserver(([entry]) => setVisible(entry.isIntersecting), {
      threshold: 0,
    });
    if (host.current) observer.observe(host.current);
    return () => observer.disconnect();
  }, []);
  useEffect(() => {
    const update = () => setPageVisible(!document.hidden);
    document.addEventListener("visibilitychange", update);
    return () => document.removeEventListener("visibilitychange", update);
  }, []);
  useEffect(() => {
    if (!chairModelEnabled || !visible || !wide || reduced || paused || ready) return;
    const id = window.requestIdleCallback
      ? window.requestIdleCallback(() => setReady(true), { timeout: 1200 })
      : window.setTimeout(() => setReady(true), 400);
    return () =>
      window.cancelIdleCallback ? window.cancelIdleCallback(id) : window.clearTimeout(id);
  }, [visible, wide, reduced, paused, ready]);
  useEffect(() => {
    let frame = 0;
    const update = () => {
      frame = 0;
      if (!host.current) return;
      const rect = host.current.getBoundingClientRect();
      progress.current = clamp(-rect.top / Math.max(1, rect.height));
      window.dispatchEvent(new Event("chair-render"));
    };
    const schedule = () => {
      if (!frame) frame = window.requestAnimationFrame(update);
    };
    window.addEventListener("scroll", schedule, { passive: true });
    window.addEventListener("resize", schedule);
    schedule();
    return () => {
      window.removeEventListener("scroll", schedule);
      window.removeEventListener("resize", schedule);
      window.cancelAnimationFrame(frame);
    };
  }, []);

  const showModel = chairModelEnabled && wide && !reduced && ready;
  return (
    <section className="market-hero" ref={host} aria-labelledby="market-hero-title">
      <div className="market-hero-arch" aria-hidden="true" />
      <div className="market-hero-portrait">
        <OptimizedImage
          sources={variants.hero}
          sizes="(max-width: 767px) 100vw, 58vw"
          src={images.hero}
          width={1376}
          height={900}
          alt="Editorial view inside a grooming salon"
          fetchPriority="high"
        />
        <span className="home-image-placeholder-note">Editorial image placeholder</span>
      </div>
      <div className="market-hero-chair" aria-hidden="true">
        {(!showModel || paused) && <img src="/chair-poster.svg" width="640" height="720" alt="" />}
        {showModel && (
          <Suspense fallback={<img src="/chair-poster.svg" width="640" height="720" alt="" />}>
            <HomeChairStage
              progress={progress}
              reducedMotion={false}
              visible={visible && pageVisible && !paused}
            />
          </Suspense>
        )}
      </div>
      <div className="container-page market-hero-inner">
        <div className="market-hero-copy">
          <span className="market-hero-kicker">
            <MapPin size={15} /> Made for {brand.city}
          </span>
          <h1 id="market-hero-title">
            Look good.
            <br />
            <span>Feel like you.</span>
          </h1>
          <p>Find the people and places that make your everyday feel exceptional.</p>
          <div className="market-hero-search" role="search" aria-label="Find a salon">
            <span className="market-hero-search-label">Find a salon or service</span>
            <div className="market-hero-search-fields">
              <label className="market-hero-field" htmlFor="home-area">
                Location
                <input
                  id="home-area"
                  value={area}
                  onChange={(event) => setArea(event.target.value)}
                  placeholder={`Area in ${brand.city}`}
                  autoComplete="address-level3"
                />
              </label>
              {dataMode === "http" && (
                <label className="market-hero-field" htmlFor="home-service">
                  Service
                  <input
                    id="home-service"
                    type="search"
                    maxLength={80}
                    value={service}
                    onChange={(event) => setService(event.target.value)}
                    placeholder="e.g. beard trim"
                    autoComplete="off"
                  />
                </label>
              )}
              <SearchBar
                hero
                placeholder={dataMode === "http" ? "Salon name (optional)" : "Salon or service…"}
                onSearch={(query) => {
                  const params = new URLSearchParams();
                  if (query) params.set("q", query);
                  if (area.trim()) params.set("area", area.trim());
                  if (dataMode === "http" && service.trim()) params.set("serviceQ", service.trim());
                  nav(params.size ? `/shops?${params}` : "/shops");
                }}
              />
            </div>
          </div>
          <div className="market-hero-actions">
            <Link className="market-hero-link" to="/shops">
              Explore salons <ArrowRight size={16} />
            </Link>
            <a href="#home-services">Explore services</a>
          </div>
          {dataMode === "mock" && (
            <small>Demo mode uses fictional salon data. No real booking or payment.</small>
          )}
        </div>
        <button
          className="market-motion-control"
          type="button"
          aria-pressed={paused || reduced}
          disabled={reduced}
          onClick={() => setPaused((value) => !value)}
        >
          {paused || reduced ? <Play size={15} /> : <Pause size={15} />}
          {reduced ? "Reduced motion on" : paused ? "Enable chair motion" : "Pause chair motion"}
        </button>
      </div>
    </section>
  );
}
