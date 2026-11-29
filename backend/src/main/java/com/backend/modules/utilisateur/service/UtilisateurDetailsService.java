package com.backend.modules.utilisateur.service;

import com.backend.modules.auth.security.AutorisationService;
import com.backend.modules.auth.security.UtilisateurPrincipal;
import com.backend.modules.utilisateur.entity.RoleUtilisateur;
import com.backend.modules.utilisateur.entity.Utilisateur;
import com.backend.modules.utilisateur.repository.UtilisateurRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UtilisateurDetailsService implements UserDetailsService {

    private final UtilisateurRepository utilisateurRepository;
    private final AutorisationService autorisationService;
    private final com.backend.modules.auth.security.ComptesDemo comptesDemo;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Utilisateur utilisateur = utilisateurRepository.findByEmailWithRoleAndLaboratoire(email)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Utilisateur introuvable avec l'email : " + email));
        // Compte de démo bloqué : traité comme désactivé (connexion, jetons et temps réel refusés).
        boolean actif = utilisateur.isActif() && !comptesDemo.bloque(utilisateur.getMotDePasseHash());
        return versPrincipal(utilisateur, autorisationService.effectives(utilisateur.getId(), utilisateur.getRole().getCode()), actif);
    }

    public static UtilisateurPrincipal versPrincipal(Utilisateur utilisateur, java.util.Set<String> permissions) {
        return versPrincipal(utilisateur, permissions, utilisateur.isActif());
    }

    public static UtilisateurPrincipal versPrincipal(Utilisateur utilisateur, java.util.Set<String> permissions, boolean actif) {
        RoleUtilisateur role = RoleUtilisateur.valueOf(utilisateur.getRole().getCode());
        Long laboratoireId = utilisateur.getLaboratoire() == null ? null : utilisateur.getLaboratoire().getId();
        String nomSchema = utilisateur.getLaboratoire() == null ? null : utilisateur.getLaboratoire().getNomSchema();
        String statutLaboratoire = utilisateur.getLaboratoire() == null ? null : utilisateur.getLaboratoire().getStatut();
        return UtilisateurPrincipal.builder()
                .id(utilisateur.getId())
                .email(utilisateur.getEmail())
                .password(utilisateur.getMotDePasseHash())
                .nomComplet(utilisateur.getNomComplet())
                .role(role)
                .laboratoireId(laboratoireId)
                .nomSchema(nomSchema)
                .statutLaboratoire(statutLaboratoire)
                .actif(actif)
                .mustChangePassword(utilisateur.isMustChangePassword())
                .doubleAuthentification(utilisateur.isDoubleAuthentification())
                .permissions(permissions == null ? java.util.Set.of() : permissions)
                .build();
    }
}
