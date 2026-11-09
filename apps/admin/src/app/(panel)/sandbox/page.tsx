import { SandboxPanel } from "@/components/sandbox/sandbox-panel";
import { SandboxShippingPanel } from "@/components/sandbox/sandbox-shipping-panel";
export const metadata = { title: "Sandbox" };

export default function SandboxPage() {
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-semibold">Sandbox kontrolü</h1>
      <SandboxPanel />
      <SandboxShippingPanel />
    </div>
  );
}
