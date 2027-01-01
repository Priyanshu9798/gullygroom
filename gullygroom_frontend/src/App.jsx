// Root application providers and route-wide document behavior.
import { Component, Suspense, useEffect, useState } from "react";
import { BrowserRouter, useLocation } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Toaster } from "@/components/ui/sonner";
import { Shell } from "@/components/shared/shell";
import { StatusPage } from "@/features/public/status";
import { AppRoutes } from "@/app/routes";

export { AppRoutes } from "@/app/routes";
function ScrollToTop() {
  const { pathname } = useLocation();
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [pathname]);
  return null;
}

function PrivateRouteIndexing() {
  const { pathname } = useLocation();
  useEffect(() => {
    let robots = document.querySelector('meta[name="robots"]');
    if (!robots) {
      robots = document.createElement("meta");
      robots.name = "robots";
      document.head.appendChild(robots);
    }
    // Salon detail stays noindex until its ACTIVE public record has loaded.
    const publicSalonLoaded =
      /^\/shops\/[^/]+$/.test(pathname) && document.getElementById("public-salon-structured-data");
    robots.content =
      pathname === "/" || pathname === "/shops" || publicSalonLoaded
        ? "index, follow"
        : "noindex, nofollow";
  }, [pathname]);
  return null;
}

class AppErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false };
  }

  static getDerivedStateFromError() {
    return { hasError: true };
  }

  render() {
    if (this.state.hasError) {
      return <StatusPage kind="unexpected-error" />;
    }
    return this.props.children;
  }
}

export default function App() {
  const [queryClient] = useState(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: {
            retry: false,
            staleTime: 30000,
            refetchOnWindowFocus: false,
          },
        },
      }),
  );

  const routerBase =
    import.meta.env.BASE_URL && import.meta.env.BASE_URL !== "/"
      ? import.meta.env.BASE_URL.replace(/\/+$/, "")
      : "/";

  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter basename={routerBase}>
        <ScrollToTop />
        <PrivateRouteIndexing />
        <AppErrorBoundary>
          <Shell>
            <Suspense
              fallback={
                <div className="container-page section">
                  <div className="skeleton-card" />
                </div>
              }
            >
              <AppRoutes />
            </Suspense>
          </Shell>
        </AppErrorBoundary>
        <Toaster position="top-right" />
      </BrowserRouter>
    </QueryClientProvider>
  );
}
