import { useEffect, useRef, useState } from "react";
import * as THREE from "three";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";

const stops = [
  {
    x: 0.58,
    y: -0.18,
    scale: 0.96,
    rotation: -0.34,
    camera: [0, 0.77, 3.45],
    look: [0, 0.54, 0],
    key: 2.8,
    rim: 1.0,
  },
  {
    x: -0.57,
    y: -0.16,
    scale: 0.98,
    rotation: 0.7,
    camera: [0, 0.8, 3.35],
    look: [0, 0.54, 0],
    key: 2.4,
    rim: 1.3,
  },
];

const clamp = (value, min, max) => Math.min(max, Math.max(min, value));
const mix = (a, b, t) => a + (b - a) * t;

export default function ChairStage({ progress, reducedMotion, visible }) {
  const mount = useRef(null);
  const sceneState = useRef(null);
  const visibleRef = useRef(visible);
  const reducedMotionRef = useRef(reducedMotion);
  const [stageState, setStageState] = useState("loading");

  useEffect(() => {
    const host = mount.current;
    if (!host || !window.WebGLRenderingContext) {
      setStageState("fallback");
      return;
    }

    let renderer;
    try {
      renderer = new THREE.WebGLRenderer({
        antialias: true,
        alpha: true,
        powerPreference: "low-power",
      });
    } catch {
      setStageState("fallback");
      return;
    }

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(34, 1, 0.1, 30);
    const ambient = new THREE.HemisphereLight(0xfff2de, 0x473f39, 1.65);
    const key = new THREE.DirectionalLight(0xffe3b5, 2.2);
    key.position.set(-2.5, 4, 4);
    const rim = new THREE.DirectionalLight(0xffffff, 0.7);
    rim.position.set(2.5, 2.4, -2.5);
    scene.add(ambient, key, rim);

    // A small translucent contact patch grounds the model without a shadow-map pass.
    const shadowCanvas = document.createElement("canvas");
    shadowCanvas.width = shadowCanvas.height = 256;
    const ctx = shadowCanvas.getContext("2d");
    const gradient = ctx.createRadialGradient(128, 128, 12, 128, 128, 125);
    gradient.addColorStop(0, "rgba(25,18,14,.62)");
    gradient.addColorStop(1, "rgba(25,18,14,0)");
    ctx.fillStyle = gradient;
    ctx.fillRect(0, 0, 256, 256);
    const shadowTexture = new THREE.CanvasTexture(shadowCanvas);
    const shadow = new THREE.Mesh(
      new THREE.PlaneGeometry(1.65, 1.25),
      new THREE.MeshBasicMaterial({
        map: shadowTexture,
        transparent: true,
        depthWrite: false,
        opacity: 0.88,
      }),
    );
    shadow.rotation.x = -Math.PI / 2;
    shadow.position.y = -0.245;
    scene.add(shadow);

    renderer.setClearColor(0x000000, 0);
    renderer.outputColorSpace = THREE.SRGBColorSpace;
    renderer.toneMapping = THREE.ACESFilmicToneMapping;
    renderer.toneMappingExposure = 1.5;
    renderer.setPixelRatio(
      Math.min(window.devicePixelRatio || 1, window.innerWidth < 700 ? 1.25 : 1.75),
    );
    host.appendChild(renderer.domElement);

    let chair;
    let disposed = false;
    let frame = 0;
    let canRender = true;
    let isVisible = visibleRef.current;
    let still = reducedMotionRef.current;
    const resize = () => {
      const width = host.clientWidth;
      const height = host.clientHeight;
      if (!width || !height) return;
      camera.aspect = width / height;
      camera.updateProjectionMatrix();
      renderer.setSize(width, height, false);
      requestFrame();
    };
    const render = () => {
      frame = 0;
      if (!chair || !canRender || !isVisible || disposed) return;
      const t = still ? Math.round(clamp(progress.current, 0, 1)) : clamp(progress.current, 0, 1);
      const a = stops[0];
      const b = stops[1];
      const mobile = window.innerWidth < 700;
      const xFactor = mobile ? 0.15 : 1;
      chair.position.set(mix(a.x, b.x, t) * xFactor, mix(a.y, b.y, t) + (mobile ? -0.4 : 0), 0);
      chair.rotation.y = mix(a.rotation, b.rotation, t);
      const scale = mix(a.scale, b.scale, t) * (mobile ? 0.73 : 1);
      chair.scale.setScalar(scale);
      camera.position.set(...a.camera.map((v, i) => mix(v, b.camera[i], t)));
      if (mobile) camera.position.z += 0.62;
      camera.lookAt(...a.look.map((v, i) => mix(v, b.look[i], t)));
      key.intensity = mix(a.key, b.key, t);
      rim.intensity = mix(a.rim, b.rim, t);
      shadow.position.x = chair.position.x;
      shadow.position.y = chair.position.y - 0.245 * scale - 0.01;
      shadow.material.opacity = 0.88;
      renderer.render(scene, camera);
    };
    const requestFrame = () => {
      if (!frame && canRender && !disposed) frame = requestAnimationFrame(render);
    };
    const onProgress = () => requestFrame();
    window.addEventListener("chair-render", onProgress);
    const loader = new GLTFLoader();
    loader.load(
      "/barber-chair.glb",
      (gltf) => {
        if (disposed) return;
        chair = gltf.scene;
        // The supplied model has two textured material groups, body and swivel.
        // They do not isolate upholstery from metal; preserve both original textures.
        chair.traverse((object) => {
          if (object.isMesh) object.frustumCulled = false;
        });
        scene.add(chair);
        sceneState.current = {
          requestFrame,
          setVisible(next) {
            isVisible = next;
            if (next) requestFrame();
          },
          setReduced(next) {
            still = next;
            requestFrame();
          },
        };
        setStageState("ready");
        resize();
      },
      undefined,
      () => setStageState("fallback"),
    );
    const lost = (event) => {
      event.preventDefault();
      canRender = false;
      setStageState("fallback");
    };
    renderer.domElement.addEventListener("webglcontextlost", lost);
    window.addEventListener("resize", resize);
    resize();
    return () => {
      disposed = true;
      canRender = false;
      sceneState.current = null;
      cancelAnimationFrame(frame);
      window.removeEventListener("resize", resize);
      window.removeEventListener("chair-render", onProgress);
      renderer.domElement.removeEventListener("webglcontextlost", lost);
      scene.traverse((object) => {
        if (object.geometry) object.geometry.dispose();
        if (object.material) {
          for (const material of [object.material].flat()) {
            for (const value of Object.values(material)) if (value?.isTexture) value.dispose();
            material.dispose();
          }
        }
      });
      shadowTexture.dispose();
      renderer.dispose();
      renderer.domElement.remove();
    };
  }, [progress]);

  useEffect(() => {
    visibleRef.current = visible;
    sceneState.current?.setVisible(visible);
  }, [visible]);
  useEffect(() => {
    reducedMotionRef.current = reducedMotion;
    sceneState.current?.setReduced(reducedMotion);
  }, [reducedMotion]);

  return (
    <div className={`stage ${visible ? "stage-visible" : ""}`} ref={mount} aria-hidden="true">
      {stageState !== "ready" && (
        <div className="stage-fallback">
          <img src="/chair-poster.svg" alt="" className="chair-poster" />
          <span>{stageState === "loading" ? "Preparing the chair" : "Chair illustration"}</span>
        </div>
      )}
    </div>
  );
}
