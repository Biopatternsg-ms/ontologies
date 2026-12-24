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
import com.biopatternsg.domain.port.in.SendBiologicalObjectToQueue;
import com.biopatternsg.domain.port.out.producers.MeshQueueSender;
import com.biopatternsg.domain.port.out.repositories.BiologicalObjectsRepository;
import com.biopatternsg.domain.port.out.repositories.MeshOntologyRepository;
import com.biopatternsg.shared.LogSanitizer;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Optional;

@Slf4j
@RequiredArgsConstructor
@ApplicationScoped
public class SendBiologicalObjectToQueueUseCase implements SendBiologicalObjectToQueue {

    private final MeshOntologyRepository meshOntologyRepository;
    private final MeshQueueSender meshRabbitSender;
    private final BiologicalObjectsRepository biologicalObjectsRepository;

    @Override
    public void execute(BiologicalObject biologicalObject) {
        if (biologicalObject == null) {
            log.warn("BiologicalObject is null, skipping queue dispatch");
            return;
        }

        Optional<String> meshUiOpt = MeshIdentifierResolver.extractMeshUi(biologicalObject);
        if (meshUiOpt.isEmpty()) {
            log.warn("Skipping queue dispatch for biologicalObject id={}: no valid MESH identifier found",
                    LogSanitizer.sanitize(biologicalObject.getId()));
            return;
        }

        String meshUi = meshUiOpt.get();
        Optional<MeshInfo> existingByMeshUi = meshOntologyRepository.findByMeshUi(meshUi);
        if (existingByMeshUi.isPresent()) {
            String existingMeshId = existingByMeshUi.get().getMeshId();
            log.info("Mesh tree for meshUi={} already exists (meshId={}), updating biological object and skipping queue dispatch",
                    LogSanitizer.sanitize(meshUi), LogSanitizer.sanitize(existingMeshId));
            biologicalObjectsRepository.updateMeshId(biologicalObject.getId(), existingMeshId);
            return;
        }

        Optional<String> effectiveNameOpt = BiologicalObjectNameResolver.resolveEffectiveName(biologicalObject);
        if (effectiveNameOpt.isPresent() && isSavedName(effectiveNameOpt.get())) {
            log.info("Mesh tree for {} already exists, skipping queue dispatch",
                    LogSanitizer.sanitize(effectiveNameOpt.get()));
            return;
        }

        if (isSavedSynonyms(biologicalObject.getSynonyms())) {
            log.info("Mesh tree for meshUi={} already exists by synonyms, skipping queue dispatch",
                    LogSanitizer.sanitize(meshUi));
            return;
        }

        meshRabbitSender.senderBiologicalObject(biologicalObject);
    }

    private boolean isSavedSynonyms(List<String> synonyms) {
        if (synonyms == null || synonyms.isEmpty()) {
            return false;
        }
        Optional<MeshInfo> bySynonyms = meshOntologyRepository.findBySynonyms(synonyms);
        return bySynonyms.isPresent();
    }

    private boolean isSavedName(String name) {
        Optional<MeshInfo> byName = meshOntologyRepository.findByName(name);
        return byName.isPresent();
    }
}
