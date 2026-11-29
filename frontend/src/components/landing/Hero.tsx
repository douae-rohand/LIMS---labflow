import { Link } from "@tanstack/react-router";
import { motion } from "framer-motion";
import { ArrowRight, Building2, CheckCircle2, UserRound } from "lucide-react";
import { Badge, Card, IconBox } from "@/components/lab";
import { Container } from "@/components/layout/Container";
import { hero } from "@/data/landing";
import { photos } from "@/data/images";
import { useLandingPublic } from "@/hooks/useLandingPublic";
import { fadeUp, levitate, scaleIn, staggerContainer } from "@/lib/motion";
import { DashboardMockup } from "./Mockups";
import { Photo } from "./Photo";

export function Hero() {
  const { data, isPending } = useLandingPublic();
  const nombreLabs = data?.statistiques?.nombreLaboratoiresActifs;
  const badge =
    nombreLabs == null
      ? hero.badge
      : `${nombreLabs} laboratoire${nombreLabs > 1 ? "s" : ""} actif${nombreLabs > 1 ? "s" : ""}`;

  return (
    <section className="relative overflow-hidden pt-10 pb-20 sm:pt-16">
      <div className="halo halo-drift -top-32 -left-24 size-[28rem] bg-mint-200/70" />
      <div className="halo halo-drift top-40 -right-32 size-[26rem] bg-accent-lime/30" />
      <Container className="relative grid items-center gap-12 lg:grid-cols-[1.05fr_1fr]">
        <motion.div
          variants={staggerContainer(0.08)}
          initial="hidden"
          animate="show"
          className="flex flex-col items-start gap-6"
        >
          <motion.div variants={fadeUp}>
            <Badge variant="lime" dot>
              {badge}
            </Badge>
          </motion.div>
          <motion.h1
            variants={fadeUp}
            className="text-4xl leading-[1.05] font-extrabold text-ink-900 sm:text-5xl lg:text-6xl"
          >
            Digitalisez tout le cycle d'analyse de votre{" "}
            <span className="text-brand-600">laboratoire</span>
          </motion.h1>
          <motion.p variants={fadeUp} className="max-w-xl text-lg text-muted-foreground">
            {hero.subtitle}
          </motion.p>
          {/* Un accès par profil : le visiteur choisit d'emblée son parcours. */}
          <motion.div variants={fadeUp} className="grid w-full max-w-xl gap-3 sm:grid-cols-2">
            <Link
              to="/laboratoires"
              className="group flex flex-col gap-1 rounded-2xl border border-brand-900/15 bg-card p-4 shadow-sm transition hover:-translate-y-0.5 hover:border-brand-900/40 focus-visible:outline-2 focus-visible:outline-brand-900"
            >
              <span className="flex items-center gap-2 font-bold text-ink-900">
                <UserRound className="size-5 text-brand-600" aria-hidden="true" /> Je suis patient ou client
              </span>
              <span className="text-sm text-muted-foreground">Trouver un laboratoire et demander une analyse.</span>
              <span className="mt-1 inline-flex items-center gap-1 text-sm font-semibold text-brand-900">
                Voir les laboratoires <ArrowRight className="size-4 transition group-hover:translate-x-0.5" aria-hidden="true" />
              </span>
            </Link>
            <Link
              to="/integration"
              className="group flex flex-col gap-1 rounded-2xl bg-brand-900 p-4 text-primary-foreground shadow-sm transition hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-brand-900"
            >
              <span className="flex items-center gap-2 font-bold">
                <Building2 className="size-5 text-accent-lime" aria-hidden="true" /> Je suis un laboratoire
              </span>
              <span className="text-sm text-primary-foreground/75">Digitaliser mes analyses avec LabFlow.</span>
              <span className="mt-1 inline-flex items-center gap-1 text-sm font-semibold">
                {hero.primaryCta} <ArrowRight className="size-4 transition group-hover:translate-x-0.5" aria-hidden="true" />
              </span>
            </Link>
          </motion.div>
          <a href="#workflow" className="text-sm font-semibold text-brand-900 underline-offset-4 hover:underline">
            {hero.secondaryCta}
          </a>
          <motion.ul variants={fadeUp} className="flex flex-wrap gap-x-5 gap-y-2 text-sm text-ink-900/80">
            {["Multi-laboratoires", "Double validation", "Audit immuable"].map((t) => (
              <li key={t} className="flex items-center gap-1.5">
                <CheckCircle2 className="size-4 text-brand-600" aria-hidden="true" />
                {t}
              </li>
            ))}
          </motion.ul>
        </motion.div>

        <motion.div variants={scaleIn} initial="hidden" animate="show" className="relative">
          <Photo
            eager
            src={photos.teamLab.src}
            alt={photos.teamLab.alt}
            className="aspect-[4/3.4] w-full"
          />
          <motion.div
            {...levitate(8, 6)}
            className="absolute -bottom-10 -left-4 w-[78%] sm:-left-10 sm:w-[62%]"
          >
            <DashboardMockup
              loading={isPending}
              nombreLaboratoires={data?.statistiques?.nombreLaboratoiresActifs}
              nombreRoles={data?.statistiques?.nombreRoles}
              laboratoires={data?.laboratoires}
            />
          </motion.div>
        </motion.div>
      </Container>

      <Container className="relative mt-24 lg:mt-20">
        <motion.div
          variants={staggerContainer(0.08)}
          initial="hidden"
          whileInView="show"
          viewport={{ once: true, amount: 0.3 }}
          className="grid gap-4 md:grid-cols-3"
        >
          {hero.bento.map((b, i) => (
            <motion.div key={b.title} variants={fadeUp}>
              <Card
                variant={i === 1 ? "dark" : "glossy"}
                className="hover-lift flex h-full items-start gap-4"
              >
                <IconBox icon={b.icon} variant={i === 1 ? "lime" : "mint"} />
                <div>
                  <h3 className="font-bold">{b.title}</h3>
                  <p className={i === 1 ? "mt-1 text-sm text-primary-foreground/75" : "mt-1 text-sm text-muted-foreground"}>
                    {b.description}
                  </p>
                </div>
              </Card>
            </motion.div>
          ))}
        </motion.div>
      </Container>
    </section>
  );
}
