package com.backend.modules.essai.service;

import com.backend.common.exception.ResourceNotFoundException;
import com.backend.common.security.ProprieteClient;
import com.backend.modules.echantillon.entity.Echantillon;
import com.backend.modules.echantillon.repository.EchantillonRepository;
import com.backend.modules.essai.dto.EssaiDto;
import com.backend.modules.essai.entity.LigneEssai;
import com.backend.modules.essai.repository.LigneEssaiRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EssaiService {

    private final LigneEssaiRepository ligneEssaiRepository;
    private final EchantillonRepository echantillonRepository;
    private final ProprieteClient proprieteClient;

    @Transactional(readOnly = true)
    public EssaiDto trouverParId(Long id) {
        if (!proprieteClient.clientConnecte()) {
            return toDto(charger(id));
        }
        LigneEssai ligne = ligneEssaiRepository.findById(id).orElseThrow(proprieteClient::introuvable);
        proprieteClient.exiger(ligne.getDemande());
        return toDto(ligne);
    }

    @Transactional(readOnly = true)
    public List<EssaiDto> listerParEchantillon(Long echantillonId) {
        if (proprieteClient.clientConnecte()) {
            Echantillon echantillon = echantillonRepository.findById(echantillonId)
                    .orElseThrow(proprieteClient::introuvable);
            proprieteClient.exiger(echantillon.getDemande());
        }
        return ligneEssaiRepository.findByEchantillon_Id(echantillonId).stream().map(this::toDto).toList();
    }

    private LigneEssai charger(Long id) {
        return ligneEssaiRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("LigneEssai", "id", id));
    }

    private EssaiDto toDto(LigneEssai ligne) {
        return EssaiDto.builder()
                .id(ligne.getId())
                .echantillonId(ligne.getEchantillon() == null ? null : ligne.getEchantillon().getId())
                .analyseTypeCode(ligne.getEssai() == null ? null : ligne.getEssai().getCode())
                .technicienId(ligne.getTechnicienId())
                .statut(ligne.getStatut())
                .resultatValeur(ligne.getValeur())
                .conforme(ligne.getConformite())
                .observations(ligne.getMotif())
                .dateDebut(ligne.getDateDebut())
                .dateFin(ligne.getDateFin())
                .build();
    }

}
