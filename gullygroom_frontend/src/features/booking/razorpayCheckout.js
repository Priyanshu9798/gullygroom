async function loadCheckout() {
  if (window.Razorpay) return;
  await new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.onload = resolve;
    script.onerror = () => reject(new Error("Checkout unavailable. Please retry."));
    document.head.appendChild(script);
  });
}

export async function startVisitCheckout(visitId, post) {
  await loadCheckout();
  const order = await post("/" + visitId + "/order");
  await new Promise((resolve, reject) => {
    const modal = new window.Razorpay({
      ...order,
      name: "GullyGroom",
      description: "Test deposit",
      handler: (data) =>
        post("/" + visitId + "/verify", data).then(
          (result) =>
            result.received
              ? resolve()
              : reject(new Error("Capture pending. Check payment again.")),
          reject,
        ),
      modal: {
        ondismiss: () => reject(new Error("Checkout closed. Check payment before retrying.")),
      },
    });
    modal.on?.("payment.failed", () => {
      reject(new Error("Payment failed. Check payment before retrying."));
      modal.close?.();
    });
    modal.open();
  });
}
