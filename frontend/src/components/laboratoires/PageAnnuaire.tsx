import { BarreFiltresLaboratoires, useFiltresLaboratoires } from "@/components/laboratoires/FiltresLaboratoires";
import { LaboratoireCard } from "@/components/laboratoires/LaboratoireCard";
import { CardsSkeleton, LandingState } from "@/components/landing/LandingState";
import { SectionHeader } from "@/components/lab";
import { Container } from "@/components/layout/Container";
import { useLaboratoiresPublic } from "@/hooks/useLaboratoiresPublic";
import type { BaseCatalogue } from "@/lib/redirect";

/**
 * Annuaire des laboratoires actifs, rendu à l'identique dans l'espace public et
 * dans l'espace client. `base` détermine la cible des fiches (`/laboratoires`
 * ou `/app/laboratoires`). La mise en page (PublicLayout / shell client) est
 * fournie par la route appelante.
 */
export function PageAnnuaire({ base }: { base: BaseCatalogue }) {
  const { data, isPending, error, refetch } = useLaboratoiresPublic();
  const laboratoires = data ?? [];
  const filtres = useFiltresLaboratoires(laboratoires);
  const filtered = filtres.resultat;

  return (
    <Container className="py-12 sm:py-16">
      <SectionHeader
        align="left"
        eyebrow="Laboratoires"
        title="Tous les laboratoires actifs"
        description="Filtrez par ville, domaine d'analyse ou ouverture, puis choisissez vos analyses pour faire une demande."
      />
      <div className="mt-8">
        <BarreFiltresLaboratoires etat={filtres} total={laboratoires.length} />
      </div>
      <div className="mt-10">
        <LandingState
          loading={isPending}
          error={error}
          onRetry={() => {
            void refetch();
          }}
          empty={filtered.length === 0}
          emptyMessage={
            laboratoires.length === 0
              ? "Aucun laboratoire actif n'est encore enregistré."
              : "Aucun laboratoire ne correspond à ces filtres."
          }
          skeleton={<CardsSkeleton count={3} />}
        >
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {filtered.map((lab) => (
              <LaboratoireCard key={lab.id} laboratoire={lab} base={base} />
            ))}
          </div>
        </LandingState>
      </div>
    </Container>
  );
}
