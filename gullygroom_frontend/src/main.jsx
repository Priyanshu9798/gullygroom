import { sanitizeQueues } from "./walkQueue";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import App from "./App";
import "./styles.css";
import "./styles/booking-workspace.css";
import "./features/booking/connected.css";
import "./features/public/home.css";

const warning = sanitizeQueues();
createRoot(document.getElementById("root")).render(
  <StrictMode>
    {warning && <p role="alert">{warning}</p>}
    <App />
  </StrictMode>,
);
