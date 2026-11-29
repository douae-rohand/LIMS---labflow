import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { useNavigate } from "@tanstack/react-router";
import { Building2, Check, ClipboardPlus, Clock, PackageCheck, Upload, UserPlus, UserRound, X } from "lucide-react";
import { toast } from "sonner";
import {
  creerDemandeAccueil,
  listerCatalogueAccueil,
  listerClients,
  listerPatients,
  type Patient,
  type PieceJointeUpload,
  type TypeDemandeAccueil,
} from "@/api/accueil";
import { Button, Input, Label, Textarea } from "@/components/lab";
import { Container } from "@/components/layout/Container";
import {
  BarreFiltres,
  contient,
  EnTeteResponsable,
  EtatChargement,
  FiltreSelect,
  messageErreur,
  Recherche,
} from "@/features/responsable/commun";
import { DialogueClient } from "./DialogueClient";
import { DialoguePatient } from "./DialoguePatient";
import { formaterMontant } from "./commun";

/**
 * Demande d'analyse enregistrée au guichet pour un client présent sur site.
 * Elle suit ensuite le même circuit qu'une demande en ligne : décision du responsable, etc.
 */
export function PageNouvelleDemande() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const clients = useQuery({ queryKey: ["accueil-clients"], queryFn: listerClients });
  const patients = useQuery({ queryKey: ["accueil-patients"], queryFn: listerPatients });
  const catalogue = useQuery({ queryKey: ["accueil-catalogue"], queryFn: listerCatalogueAccueil });

  const [type, setType] = useState<TypeDemandeAccueil>("PATIENT");
  const [echantillons, setEchantillons] = useState<"maintenant" | "plus-tard">("maintenant");
  const [clientId, setClientId] = useState("");
  const [patientId, setPatientId] = useState("");
  const [titre, setTitre] = useState("");
  const [objectif, setObjectif] = useState("");
  const [choisis, setChoisis] = useState<number[]>([]);
  const [recherche, setRecherche] = useState("");
  const [domaine, setDomaine] = useState("");
  const [clientOuvert, setClientOuvert] = useState(false);
  const [patientOuvert, setPatientOuvert] = useState(false);
  const [recherchePatient, setRecherchePatient] = useState("");
  const [piecesJointes, setPiecesJointes] = useState<PieceJointeUpload[]>([]);

  const essais = catalogue.data ?? [];
  const domaines = useMemo(() => {
    const parCode = new Map<string, string>();
    for (const e of essais) if (e.domaineCode) parCode.set(e.domaineCode, e.domaineLibelle ?? e.domaineCode);
    return [...parCode.entries()].sort((x, y) => x[1].localeCompare(y[1], "fr"));
  }, [essais]);
  const visibles = essais
    .filter((e) => !domaine || e.domaineCode === domaine)
    .filter((e) => !recherche.trim() || contient(e.designation, recherche) || contient(e.code, recherche));
  const selection = essais.filter((e) => choisis.includes(e.id));
  const total = selection.reduce((somme, e) => somme + e.prix, 0);
  const basculer = (id: number) =>
    setChoisis((courant) => (courant.includes(id) ? courant.filter((x) => x !== id) : [...courant, id]));

  const handleAjouterPieceJointe = (event: React.ChangeEvent<HTMLInputElement>) => {
    const fichier = event.target.files?.[0];
    if (!fichier) return;
    if (piecesJointes.length >= 2) {
      toast.error("Maximum 2 pièces jointes autorisées.");
      return;
    }
    const reader = new FileReader();
    reader.onload = (e) => {
      const contenu = e.target?.result as ArrayBuffer;
      setPiecesJointes((courant) => [
        ...courant,
        {
          nomFichier: fichier.name,
          typeMime: fichier.type,
          contenu,
        },
      ]);
    };
    reader.readAsArrayBuffer(fichier);
    event.target.value = "";
  };

  const handleSupprimerPieceJointe = (index: number) => {
    setPiecesJointes((courant) => courant.filter((_, i) => i !== index));
  };

  const patient = type === "PATIENT";
  const manquant = patient && !patientId ? "Choisissez le patient."
    : !patient && !clientId ? "Choisissez le client."
      : !titre.trim() ? "Indiquez l'intitulé de la demande."
        : choisis.length === 0 ? "Choisissez au moins une analyse."
        : piecesJointes.length > 2 ? "Maximum 2 pièces jointes autorisées." : null;

  const creation = useMutation({
    mutationFn: () => creerDemandeAccueil({
      type,
      clientUtilisateurId: !patient && clientId ? Number(clientId) : undefined,
      patientId: patientId ? Number(patientId) : undefined,
      titre: titre.trim(),
      objectif: objectif.trim() || undefined,
      essaiIds: choisis,
      piecesJointes: piecesJointes.length > 0 ? piecesJointes : undefined,
    }),
    onSuccess: async (demande) => {
      await queryClient.invalidateQueries({ queryKey: ["accueil-demandes"] });
      await queryClient.invalidateQueries({ queryKey: ["accueil-tableau"] });
      if (!patient) {
        toast.success(`Demande ${demande.numero} enregistrée : elle attend la décision du responsable.`);
        void navigate({ to: "/app/suivi-demandes" });
      } else if (echantillons === "maintenant") {
        toast.success(`Demande ${demande.numero} acceptée : enregistrez maintenant les échantillons.`);
        void navigate({ to: "/app/reception", search: { demande: demande.id } });
      } else {
        toast.success(`Demande ${demande.numero} acceptée : échantillons attendus sous 48 h. La facture est en caisse.`);
        void navigate({ to: "/app/caisse" });
      }
    },
    onError: (erreur) => toast.error(messageErreur(erreur, "La demande n'a pas pu être enregistrée.")),
  });

  return (
    <Container className="py-8">
      <EnTeteResponsable
        icone={ClipboardPlus}
        titre="Nouvelle demande"
        description="Patient sur site : la demande est acceptée aussitôt et ses échantillons sont reçus ici (48 h maximum). Client avec compte : la demande suit le circuit en ligne et le responsable l'accepte ou la refuse."
      />

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_22rem]">
        <div className="flex min-w-0 flex-col gap-5">
          {/* Demandeur */}
          <section className="rounded-2xl border border-brand-900/10 bg-card p-5">
            <h2 className="mb-4 text-sm font-extrabold text-ink-900">1. Demandeur</h2>
            <div className="mb-4 grid gap-2 sm:grid-cols-2" role="radiogroup" aria-label="Type de demande">
              {([
                ["PATIENT", UserRound, "Patient sur site", "Personne présente au guichet, sans compte. Demande acceptée d'office."],
                ["CLIENT", Building2, "Client avec compte", "Entreprise ou particulier inscrit. Le responsable accepte ou refuse."],
              ] as const).map(([valeur, Icone, libelle, detail]) => (
                <button key={valeur} type="button" role="radio" aria-checked={type === valeur} onClick={() => setType(valeur)}
                  className={`flex items-start gap-3 rounded-xl border px-4 py-3 text-left ${
                    type === valeur ? "border-brand-900 bg-brand-900/5" : "border-brand-900/10 hover:border-brand-900/40"
                  }`}>
                  <Icone className="mt-0.5 size-5 shrink-0 text-brand-900" aria-hidden="true" />
                  <span>
                    <span className="block text-sm font-semibold text-ink-900">{libelle}</span>
                    <span className="block text-xs text-muted-foreground">{detail}</span>
                  </span>
                </button>
              ))}
            </div>
            <div className="grid gap-4 md:grid-cols-2">
              {!patient && (
              <div className="flex flex-col gap-1.5">
                <div className="flex items-center justify-between">
                  <Label htmlFor="nd-client">Client *</Label>
                  <button type="button" onClick={() => setClientOuvert(true)}
                    className="inline-flex items-center gap-1 text-xs font-semibold text-brand-900 hover:underline">
                    <UserPlus className="size-3.5" aria-hidden="true" /> Nouveau client
                  </button>
                </div>
                <FiltreSelect className="w-full" libelle="Client" tous={clients.isLoading ? "Chargement…" : "Choisir le client"}
                  valeur={clientId} onChange={setClientId}
                  options={(clients.data ?? []).map((c) => [String(c.utilisateurId),
                    `${c.raisonSociale || c.nomComplet} — ${c.email}`])} />
              </div>
              )}
              <div className="flex flex-col gap-1.5">
                <div className="flex items-center justify-between">
                  <Label htmlFor="nd-patient">{patient ? "Patient *" : "Patient (facultatif)"}</Label>
                  <button type="button" onClick={() => setPatientOuvert(true)}
                    className="inline-flex items-center gap-1 text-xs font-semibold text-brand-900 hover:underline">
                    <UserPlus className="size-3.5" aria-hidden="true" /> Nouveau patient
                  </button>
                </div>
                <SelecteurPatient
                  patients={patients.data ?? []}
                  valeur={patientId}
                  onChange={setPatientId}
                  recherche={recherchePatient}
                  onRecherche={setRecherchePatient}
                  obligatoire={patient}
                  onNouveau={() => setPatientOuvert(true)}
                />
              </div>
              <div className="flex flex-col gap-1.5 md:col-span-2">
                <Label htmlFor="nd-titre">Intitulé *</Label>
                <Input id="nd-titre" maxLength={255} value={titre} onChange={(e) => setTitre(e.target.value)}
                  placeholder="Ex. Bilan sanguin annuel, analyse de l'eau du puits…" />
              </div>
              <div className="flex flex-col gap-1.5 md:col-span-2">
                <Label htmlFor="nd-objectif">Objectif (facultatif)</Label>
                <Textarea id="nd-objectif" rows={2} maxLength={2000} value={objectif} onChange={(e) => setObjectif(e.target.value)} />
              </div>
            </div>
          </section>

          {/* Pièces jointes */}
          <section className="rounded-2xl border border-brand-900/10 bg-card p-5">
            <h2 className="mb-4 text-sm font-extrabold text-ink-900">Pièces jointes (max 2)</h2>
            <div className="flex flex-col gap-3">
              <div className="flex items-center gap-3">
                <Label htmlFor="nd-pieces-jointes" className="shrink-0">
                  <Upload className="size-4" aria-hidden="true" />
                </Label>
                <Input
                  id="nd-pieces-jointes"
                  type="file"
                  accept=".pdf,.doc,.docx,.jpg,.jpeg,.png"
                  disabled={piecesJointes.length >= 2}
                  onChange={handleAjouterPieceJointe}
                  className="flex-1"
                />
                <span className="text-xs text-muted-foreground">{piecesJointes.length}/2</span>
              </div>
              {piecesJointes.length > 0 && (
                <ul className="flex flex-col gap-2">
                  {piecesJointes.map((piece, index) => (
                    <li key={index} className="flex items-center justify-between rounded-lg border border-brand-900/10 bg-surface-alt px-3 py-2">
                      <span className="text-sm text-ink-900">{piece.nomFichier}</span>
                      <button
                        type="button"
                        onClick={() => handleSupprimerPieceJointe(index)}
                        className="shrink-0 text-muted-foreground hover:text-ink-900"
                      >
                        <X className="size-4" aria-hidden="true" />
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </section>

          {/* Analyses */}
          <section className="rounded-2xl border border-brand-900/10 bg-card p-5">
            <h2 className="mb-4 text-sm font-extrabold text-ink-900">2. Analyses demandées</h2>
            <BarreFiltres>
              <Recherche className="w-full lg:flex-1" valeur={recherche} onChange={setRecherche} placeholder="Rechercher une analyse…" />
              <FiltreSelect className="w-full lg:w-52" libelle="Filtrer par domaine" tous="Tous les domaines"
                valeur={domaine} onChange={setDomaine} options={domaines} />
            </BarreFiltres>
            <EtatChargement
              chargement={catalogue.isLoading}
              erreur={catalogue.isError}
              vide={!catalogue.isLoading && visibles.length === 0}
              messageVide={essais.length === 0 ? "Aucune analyse active dans le catalogue." : "Aucune analyse ne correspond."}
              onReessayer={() => void catalogue.refetch()}
            />
            {visibles.length > 0 && (
              <ul className="grid max-h-[28rem] gap-2 overflow-y-auto pr-1 md:grid-cols-2">
                {visibles.map((essai) => {
                  const coche = choisis.includes(essai.id);
                  return (
                    <li key={essai.id}>
                      <button
                        type="button"
                        aria-pressed={coche}
                        onClick={() => basculer(essai.id)}
                        className={`flex w-full items-start gap-3 rounded-xl border px-3 py-2.5 text-left transition-colors ${
                          coche ? "border-brand-900 bg-brand-900/5" : "border-brand-900/10 hover:border-brand-900/40"
                        }`}
                      >
                        <span className={`mt-0.5 flex size-5 shrink-0 items-center justify-center rounded-md border ${
                          coche ? "border-brand-900 bg-brand-900 text-primary-foreground" : "border-brand-900/30"
                        }`}>
                          {coche && <Check className="size-3.5" aria-hidden="true" />}
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block text-sm font-semibold text-ink-900">{essai.designation}</span>
                          <span className="block text-xs text-muted-foreground">{essai.code} · {essai.domaineLibelle ?? "Sans domaine"}</span>
                        </span>
                        <span className="shrink-0 text-sm font-semibold text-ink-900">{formaterMontant(essai.prix)}</span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>

          {patient && (
            <section className="rounded-2xl border border-brand-900/10 bg-card p-5">
              <h2 className="mb-1 text-sm font-extrabold text-ink-900">3. Échantillons</h2>
              <p className="mb-4 text-xs text-muted-foreground">
                Sans échantillon reçu sous 48 h, la demande est annulée automatiquement (facture annulée par un avoir), sauf si le patient a déjà payé (même partiellement).
              </p>
              <div className="grid gap-2 sm:grid-cols-2" role="radiogroup" aria-label="Échantillons">
                {([
                  ["maintenant", PackageCheck, "Déposés maintenant", "Après l'enregistrement, la réception s'ouvre pour saisir les échantillons et leur conformité."],
                  ["plus-tard", Clock, "Apportés plus tard", "Le patient a 48 h pour déposer ses échantillons. Il peut payer dès maintenant en caisse."],
                ] as const).map(([valeur, Icone, libelle, detail]) => (
                  <button key={valeur} type="button" role="radio" aria-checked={echantillons === valeur}
                    onClick={() => setEchantillons(valeur)}
                    className={`flex items-start gap-3 rounded-xl border px-4 py-3 text-left ${
                      echantillons === valeur ? "border-brand-900 bg-brand-900/5" : "border-brand-900/10 hover:border-brand-900/40"
                    }`}>
                    <Icone className="mt-0.5 size-5 shrink-0 text-brand-900" aria-hidden="true" />
                    <span>
                      <span className="block text-sm font-semibold text-ink-900">{libelle}</span>
                      <span className="block text-xs text-muted-foreground">{detail}</span>
                    </span>
                  </button>
                ))}
              </div>
            </section>
          )}
        </div>

        {/* Récapitulatif */}
        <aside className="h-fit rounded-2xl border border-brand-900/10 bg-card p-5 xl:sticky xl:top-4">
          <h2 className="text-sm font-extrabold text-ink-900">Récapitulatif</h2>
          {selection.length === 0 ? (
            <p className="mt-3 text-sm text-muted-foreground">Aucune analyse choisie.</p>
          ) : (
            <ul className="mt-3 flex flex-col gap-1.5 text-sm">
              {selection.map((e) => (
                <li key={e.id} className="flex items-start justify-between gap-2">
                  <span className="min-w-0 text-ink-900">{e.designation}</span>
                  <span className="shrink-0 text-muted-foreground">{formaterMontant(e.prix)}</span>
                </li>
              ))}
            </ul>
          )}
          <div className="mt-4 flex items-center justify-between border-t border-brand-900/10 pt-3">
            <span className="text-sm font-semibold text-ink-900">Total</span>
            <span className="text-lg font-extrabold text-ink-900">{formaterMontant(total)}</span>
          </div>
          <p className="mt-2 text-xs text-muted-foreground">
            {patient ? "La facture est émise aussitôt : le patient peut payer en caisse." : "La facture sera émise si le responsable accepte la demande."}
          </p>
          {manquant && <p className="mt-3 text-xs font-semibold text-amber-800">{manquant}</p>}
          <Button className="mt-4 w-full" loading={creation.isPending} disabled={manquant !== null} onClick={() => creation.mutate()}>
            {patient && echantillons === "maintenant" ? "Enregistrer et réceptionner" : "Enregistrer la demande"}
          </Button>
        </aside>
      </div>

      <DialogueClient ouvert={clientOuvert}
        onFermer={() => { setClientOuvert(false); void queryClient.invalidateQueries({ queryKey: ["accueil-clients"] }); }} />
      <DialoguePatient ouvert={patientOuvert} patient={null}
        onEnregistre={(p) => { setPatientId(String(p.id)); setRecherchePatient(""); }}
        onChoisir={(p) => { setPatientId(String(p.id)); setRecherchePatient(""); }}
        onFermer={() => { setPatientOuvert(false); void queryClient.invalidateQueries({ queryKey: ["accueil-patients"] }); }} />
    </Container>
  );
}

const normaliser = (valeur: string | null | undefined) =>
  (valeur ?? "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().trim();
const chiffresTel = (valeur: string | null | undefined) => (valeur ?? "").replace(/\D/g, "");

/** Recherche du patient par nom, code, CIN ou téléphone ; le patient choisi s'affiche en résumé. */
function SelecteurPatient({ patients, valeur, onChange, recherche, onRecherche, obligatoire, onNouveau }: {
  patients: Patient[];
  valeur: string;
  onChange: (id: string) => void;
  recherche: string;
  onRecherche: (texte: string) => void;
  obligatoire: boolean;
  onNouveau: () => void;
}) {
  const choisi = patients.find((p) => String(p.id) === valeur);
  if (choisi) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-brand-900/30 bg-brand-900/5 px-3 py-2">
        <div className="min-w-0">
          <p className="font-semibold text-ink-900">{choisi.prenom} {choisi.nom} <span className="font-normal text-muted-foreground">({choisi.code})</span></p>
          <p className="text-xs text-muted-foreground">
            {[choisi.cin ? `CIN ${choisi.cin}` : "Sans CIN", choisi.telephone, choisi.dateNaissance].filter(Boolean).join(" · ")}
          </p>
        </div>
        <Button type="button" size="sm" variant="ghost" onClick={() => onChange("")}>Changer</Button>
      </div>
    );
  }
  const texte = normaliser(recherche);
  const tel = chiffresTel(recherche);
  const resultats = texte.length < 2 ? [] : patients.filter((p) =>
    normaliser(`${p.prenom} ${p.nom}`).includes(texte)
    || normaliser(`${p.nom} ${p.prenom}`).includes(texte)
    || normaliser(p.code).includes(texte)
    || normaliser(p.cin).includes(texte)
    || (tel.length >= 4 && chiffresTel(p.telephone).includes(tel)),
  ).slice(0, 8);
  return (
    <div className="flex flex-col gap-1.5">
      <Input id="nd-patient" value={recherche} onChange={(e) => onRecherche(e.target.value)}
        placeholder="Nom, CIN, téléphone ou code patient" autoComplete="off"
        aria-describedby="nd-patient-aide" />
      <p id="nd-patient-aide" className="text-xs text-muted-foreground">
        {obligatoire ? "Recherchez le patient avant d'en créer un : un CIN ne peut avoir qu'une fiche." : "Facultatif pour un client."}
      </p>
      {texte.length >= 2 && (
        <ul className="max-h-56 overflow-y-auto rounded-2xl border border-brand-900/10 bg-card" aria-label="Patients trouvés">
          {resultats.map((p) => (
            <li key={p.id} className="border-t border-brand-900/5 first:border-t-0">
              <button type="button" onClick={() => onChange(String(p.id))}
                className="flex w-full flex-col px-3 py-2 text-left hover:bg-surface-alt focus-visible:outline-2 focus-visible:outline-brand-900">
                <span className="font-semibold text-ink-900">{p.prenom} {p.nom} <span className="font-normal text-muted-foreground">({p.code})</span></span>
                <span className="text-xs text-muted-foreground">{[p.cin ? `CIN ${p.cin}` : "Sans CIN", p.telephone].filter(Boolean).join(" · ")}</span>
              </button>
            </li>
          ))}
          {resultats.length === 0 && (
            <li className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-xs text-muted-foreground">
              Aucun patient trouvé.
              <Button type="button" size="sm" variant="secondary" onClick={onNouveau}>Créer le patient</Button>
            </li>
          )}
        </ul>
      )}
    </div>
  );
}
