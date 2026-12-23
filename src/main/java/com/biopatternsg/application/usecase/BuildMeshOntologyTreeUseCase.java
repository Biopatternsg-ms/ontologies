/*
 * Copyright © 2026 biopatternsg (biopatternsg@gmail.com)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.biopatternsg.application.usecase;

import com.biopatternsg.application.services.BiologicalObjectNameResolver;
import com.biopatternsg.application.services.MeshIdentifierResolver;
import com.biopatternsg.domain.model.mesh.BiologicalObject;
import com.biopatternsg.domain.model.mesh.MeshInfo;
import com.biopatternsg.domain.model.mesh.SummaryMesh;
import com.biopatternsg.domain.port.in.BuildMeshOntologyTree;
import com.biopatternsg.domain.port.out.external_repositories.MeshOntologyExternalPort;
import com.biopatternsg.domain.port.out.repositories.BiologicalObjectsRepository;
import com.biopatternsg.domain.port.out.repositories.MeshOntologyRepository;
import com.biopatternsg.shared.LogSanitizer;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@RequiredArgsConstructor
@ApplicationScoped
public class BuildMeshOntologyTreeUseCase implements BuildMeshOntologyTree {

    private final MeshOntologyExternalPort meshOntologyExternalPort;
    private final MeshOntologyRepository meshOntologyRepository;
    private final BiologicalObjectsRepository biologicalObjectsRepository;

    @Override
    public void execute(BiologicalObject biologicalObject) {
        if (biologicalObject == null) {
            log.warn("Received null BiologicalObject in BuildMeshOntologyTreeUseCase");
            return;
        }

        Optional<String> meshUiOpt = MeshIdentifierResolver.extractMeshUi(biologicalObject);
        if (meshUiOpt.isEmpty()) {
            log.warn("Skipping building tree mesh for biologicalObject id={}: no valid MESH identifier found",
                    LogSanitizer.sanitize(biologicalObject.getId()));
            return;
        }

        String extractedMeshUi = meshUiOpt.get();
        String safeMeshUi = LogSanitizer.sanitize(extractedMeshUi);
        Optional<MeshInfo> existingByUi = meshOntologyRepository.findByMeshUi(extractedMeshUi);
        if (existingByUi.isPresent()) {
            String existingMeshId = existingByUi.get().getMeshId();
            log.info("Mesh tree for meshUi={} already exists (meshId={}), skipping external lookup",
                    safeMeshUi, LogSanitizer.sanitize(existingMeshId));
            biologicalObjectsRepository.updateMeshId(biologicalObject.getId(), existingMeshId);
            return;
        }

        log.info("Start building tree mesh for meshUi={}", safeMeshUi);

        Optional<String> uidOpt = resolveFirstMeshUid(extractedMeshUi);
        if (uidOpt.isEmpty()) {
            log.info("No MeSH UID found in NCBI for meshUi={}", safeMeshUi);
            return;
        }

        String uid = uidOpt.get();
        String safeUid = LogSanitizer.sanitize(uid);
        if (isSavedTerm(uid)) {
            log.info("Mesh term meshId={} already exists for meshUi={}, updating biological object",
                    safeUid, safeMeshUi);
            biologicalObjectsRepository.updateMeshId(biologicalObject.getId(), uid);
            return;
        }

        SummaryMesh summary = meshOntologyExternalPort.getSummarySynonyms(uid);
        MeshInfo rootMeshInfo = buildRootMeshInfo(biologicalObject, uid, summary);

        saveMeshTerm(rootMeshInfo);
        biologicalObjectsRepository.updateMeshId(biologicalObject.getId(), uid);
        saveAncestorTree(rootMeshInfo);

        log.info("End building tree mesh for meshUi={} (meshId={})", safeMeshUi, safeUid);
    }

    private Optional<String> resolveFirstMeshUid(String meshUi) {
        List<String> meshTermIds = meshOntologyExternalPort.getTermIds(meshUi);
        if (meshTermIds == null || meshTermIds.isEmpty()) {
            return Optional.empty();
        }
        String firstUid = meshTermIds.getFirst();
        if (firstUid == null || firstUid.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(firstUid.trim());
    }

    private String resolveMeshUi(SummaryMesh summary, String fallbackMeshUi) {
        if (summary != null && summary.getMeshUi() != null && !summary.getMeshUi().isBlank()) {
            return summary.getMeshUi().trim();
        }
        return fallbackMeshUi;
    }

    private String resolveRootName(BiologicalObject biologicalObject, SummaryMesh summary, String fallbackUid) {
        Optional<String> effectiveName = BiologicalObjectNameResolver.resolveEffectiveName(biologicalObject);
        if (effectiveName.isPresent()) {
            return effectiveName.get();
        }
        List<String> synonyms = safeList(summary == null ? null : summary.getMeshSynonyms());
        return synonyms.isEmpty() ? fallbackUid : synonyms.getFirst();
    }

    private MeshInfo buildRootMeshInfo(BiologicalObject biologicalObject, String uid, SummaryMesh summary) {
        String fallbackMeshUi = MeshIdentifierResolver.extractMeshUi(biologicalObject).orElse(null);
        String resolvedMeshUi = resolveMeshUi(summary, fallbackMeshUi);
        String displayName = resolveRootName(biologicalObject, summary, uid);
        List<String> parents = resolveRootParents(summary);
        List<String> synonyms = safeList(summary == null ? null : summary.getMeshSynonyms());
        return MeshInfo.builder()
                .meshId(uid)
                .meshUi(resolvedMeshUi)
                .name(displayName)
                .synonyms(synonyms)
                .parents(parents)
                .build();
    }

    private List<String> resolveRootParents(SummaryMesh summary) {
        if (summary == null) {
            return List.of();
        }
        List<String> headingMappedParents = safeList(summary.getHeadingMappedToList());
        if (!headingMappedParents.isEmpty()) {
            return headingMappedParents;
        }
        return safeList(summary.getParents());
    }

    private void saveAncestorTree(MeshInfo rootMatch) {
        Deque<String> termIdsQueue = new ArrayDeque<>();
        if (rootMatch.getParents() != null) {
            rootMatch.getParents().forEach(termIdsQueue::push);
        }

        while (!termIdsQueue.isEmpty()) {
            String currentTermId = termIdsQueue.pop();
            String safeTermId = LogSanitizer.sanitize(currentTermId);
            if (isSavedTerm(currentTermId)) {
                log.info("Term {} already exists", safeTermId);
                continue;
            }

            SummaryMesh currentSummaryMesh = meshOntologyExternalPort.getSummarySynonyms(currentTermId);
            MeshInfo ancestorMeshInfo = buildAncestorMeshInfo(currentTermId, currentSummaryMesh);
            saveMeshTerm(ancestorMeshInfo);
            log.info("Term {} saved", safeTermId);

            ancestorMeshInfo.getParents().forEach(termIdsQueue::push);
        }
    }

    private MeshInfo buildAncestorMeshInfo(String termId, SummaryMesh summary) {
        List<String> parents = safeList(summary == null ? null : summary.getParents());
        List<String> synonyms = safeList(summary == null ? null : summary.getMeshSynonyms());
        String name = synonyms.isEmpty() ? termId : synonyms.getFirst();
        List<String> remainingSynonyms = synonyms.size() > 1
                ? synonyms.subList(1, synonyms.size())
                : Collections.emptyList();
        String meshUi = summary == null ? null : summary.getMeshUi();

        return MeshInfo.builder()
                .meshId(termId)
                .meshUi(meshUi)
                .name(name)
                .parents(parents)
                .synonyms(remainingSynonyms)
                .build();
    }

    private List<String> safeList(Set<String> values) {
        return values == null ? List.of() : values.stream().toList();
    }

    private void saveMeshTerm(MeshInfo meshInfo) {
        meshOntologyRepository.save(meshInfo);
    }

    private boolean isSavedTerm(String term) {
        return meshOntologyRepository.findByMeshId(term).isPresent();
    }
}
