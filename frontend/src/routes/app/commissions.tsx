import { createFileRoute } from "@tanstack/react-router";
import { getSession } from "@/api/session";
import { PageCommissions } from "@/features/super-admin/laboratoires/PageCommissions";
import { EnTetePage } from "@/features/super-admin/EnTetePage";

export const Route = createFileRoute("/app/commissions")({
  beforeLoad: () => {
    if (getSession()?.user.role !== "SUPER_ADMINISTRATEUR") {
      throw Route.redirect({ to: "/app" });
    }
  },
  head: () => ({
    meta: [{ title: "Commissions — LabFlow" }],
  }),
  component: PageCommissionsRoute,
});

function PageCommissionsRoute() {
  return (
    <div className="px-4 py-6 sm:px-6 lg:px-8">
      <EnTetePage
        titre="À facturer aux laboratoires"
        description="Commission due par chaque laboratoire pour un mois, avec la facture de commission et l'export."
      />
      <PageCommissions />
    </div>
  );
}
