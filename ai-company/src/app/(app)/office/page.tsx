import { OfficeClient } from "@/components/office/OfficeClient";
import { PageHeader } from "@/components/ui";

export const metadata = { title: "3D Headquarters" };

export default function OfficePage() {
  return (
    <div>
      <PageHeader title="3D Headquarters" subtitle="Live view of your AI company. Employees move between desks, the lounge and the meeting room based on their real status in the system." />
      <OfficeClient />
    </div>
  );
}
