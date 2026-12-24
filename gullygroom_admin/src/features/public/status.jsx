// Simple message pages such as 'not found' or 'not allowed'.

import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Empty } from "@/components/shared/ui";

export function StatusPage({ kind }) {
  const copy = {
    403: ["This workspace isn’t yours", "Switch to the appropriate role to access this page."],
    404: ["That page took a wrong turn", "The page you’re looking for does not exist."],
    "session-expired": [
      "Let’s sign in again",
      "Your session is no longer available. Your appointment records are still saved.",
    ],
    "unexpected-error": [
      "This page needs another try",
      "Refresh the page or return home. No appointment has been confirmed by this message.",
    ],
  };

  const [title, description] = copy[kind] ?? copy["404"];

  return (
    <div className="container-page section">
      <Empty
        title={title}
        description={description}
        action={
          <div className="flex gap-3 justify-center">
            <Button asChild>
              <Link to="/">Back home</Link>
            </Button>
            <Button asChild variant="outline">
              <Link to="/login">Sign in</Link>
            </Button>
          </div>
        }
      />
    </div>
  );
}
