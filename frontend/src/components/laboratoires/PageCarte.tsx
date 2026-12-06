import { BarreFiltresLaboratoires, useFiltresLaboratoires } from "@/components/laboratoires/FiltresLaboratoires";
import { LaboratoireCard } from "@/components/laboratoires/LaboratoireCard";
import { LabMap } from "@/components/map/LabMap";
import { LandingState, CardsSkeleton } from "@/components/landing/LandingState";
import { Container } from "@/components/layout/Container";
import { SectionHeader } from "@/components/lab";
import { useLandingPublic } from "@/hooks/useLandingPublic";
import type { BaseCatalogue } from "@/lib/redirect";

/**
 * Carte des laboratoires actifs, rendue à l'identique dans l'espace public et
 * dans l'espace client. `base` détermine la cible du lien « Voir la fiche ».
 */
export function PageCarte({ base }: { base: BaseCatalogue }) {
  const { data, isPending, error, refetch } = useLandingPublic();
  const laboratoires = data?.laboratoires ?? [];
  const filtres = useFiltresLaboratoires(laboratoires);
  const withCoords = filtres.resultat.filter(
    (lab) => lab.latitude != null && lab.longitude != null,
  );

  return (
    <Container className="py-12 sm:py-16">
      <SectionHeader
        align="left"
        eyebrow="Carte"
        title="Laboratoires actifs au Maroc"
        description="Trouvez le laboratoire le plus proche : filtrez par ville, domaine d'analyse ou ouverture."
      />
      <div className="mt-8">
        <BarreFiltresLaboratoires etat={filtres} total={laboratoires.length} />
      </div>
      <div className="mt-6">
        <LandingState
          loading={isPending}
          error={error}
          onRetry={() => {
            void refetch();
          }}
          empty={withCoords.length === 0}
          emptyMessage={
            laboratoires.length === 0
              ? "Aucun laboratoire actif n'est encore enregistré."
              : filtres.actifs
                ? "Aucun laboratoire localisé ne correspond à ces filtres."
                : "Les laboratoires actifs n'ont pas encore de coordonnées GPS."
          }
          skeleton={<CardsSkeleton count={1} />}
        >
          <LabMap laboratoires={withCoords} variant="full" base={base} />
        </LandingState>
        {filtres.resultat.length > 0 && (
          <div className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {filtres.resultat.map((lab) => (
              <LaboratoireCard key={lab.id} laboratoire={lab} base={base} />
            ))}
          </div>
        )}
      </div>
    </Container>
  );
}
