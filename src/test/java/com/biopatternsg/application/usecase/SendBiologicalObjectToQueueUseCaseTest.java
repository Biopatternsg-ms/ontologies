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

import com.biopatternsg.domain.model.mesh.BiologicalObject;
import com.biopatternsg.domain.model.mesh.MeshInfo;
import com.biopatternsg.domain.port.out.producers.MeshQueueSender;
import com.biopatternsg.domain.port.out.repositories.BiologicalObjectsRepository;
import com.biopatternsg.domain.port.out.repositories.MeshOntologyRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SendBiologicalObjectToQueueUseCaseTest {

    @Test
    void executeResolvesSymbolWithoutMutatingBiologicalObjectAndDispatches() {
        var repo = new InMemoryMeshRepo(Optional.empty(), Optional.empty());
        var sender = new RecordingQueueSender();
        var bioRepo = new SpyBiologicalObjectsRepository();
        var useCase = new SendBiologicalObjectToQueueUseCase(repo, sender, bioRepo);

        BiologicalObject obj = BiologicalObject.builder()
                .id("1")
                .name("   ")
                .symbol("  TP53  ")
                .synonyms(List.of("p53"))
                .identifiers(List.of("HGNC:11998", "MESH:D016159"))
                .build();

        useCase.execute(obj);

        assertEquals("   ", obj.getName());
        assertEquals("D016159", repo.lastQueriedMeshUi);
        assertEquals("TP53", repo.lastQueriedName);
        assertEquals(obj, sender.dispatched);
        assertTrue(bioRepo.updates.isEmpty());
    }

    @Test
    void executeSkipsDispatchWhenMissingOrMalformedMeshIdentifier() {
        var repo = new InMemoryMeshRepo(Optional.empty(), Optional.empty());
        var sender = new RecordingQueueSender();
        var bioRepo = new SpyBiologicalObjectsRepository();
        var useCase = new SendBiologicalObjectToQueueUseCase(repo, sender, bioRepo);

        useCase.execute(null);
        useCase.execute(BiologicalObject.builder()
                .id("1")
                .symbol("TP53")
                .identifiers(List.of("HGNC:11998", "MESH:", "MESH:   "))
                .build());

        assertNull(sender.dispatched);
        assertTrue(bioRepo.updates.isEmpty());
    }

    @Test
    void executeUpdatesBiologicalObjectAndSkipsDispatchWhenMeshUiAlreadyExists() {
        var repo = new InMemoryMeshRepo(
                Optional.of(MeshInfo.builder().meshId("68016159").meshUi("D016159").name("TP53").build()),
                Optional.empty()
        );
        var sender = new RecordingQueueSender();
        var bioRepo = new SpyBiologicalObjectsRepository();
        var useCase = new SendBiologicalObjectToQueueUseCase(repo, sender, bioRepo);

        BiologicalObject obj = BiologicalObject.builder()
                .id("1")
                .symbol("TP53")
                .identifiers(List.of("MESH:D016159"))
                .build();
        useCase.execute(obj);

        assertNull(sender.dispatched);
        assertEquals("D016159", repo.lastQueriedMeshUi);
        assertEquals(List.of("1:68016159"), bioRepo.updates);
    }

    @Test
    void executeSkipsDispatchWhenResolvedNameAlreadyExists() {
        var repo = new InMemoryMeshRepo(
                Optional.empty(),
                Optional.of(MeshInfo.builder().meshId("68016159").name("TP53").build())
        );
        var sender = new RecordingQueueSender();
        var bioRepo = new SpyBiologicalObjectsRepository();
        var useCase = new SendBiologicalObjectToQueueUseCase(repo, sender, bioRepo);

        BiologicalObject obj = BiologicalObject.builder()
                .id("1")
                .symbol("TP53")
                .identifiers(List.of("MESH:D016159"))
                .build();
        useCase.execute(obj);

        assertNull(sender.dispatched);
        assertTrue(bioRepo.updates.isEmpty());
    }

    private static class SpyBiologicalObjectsRepository implements BiologicalObjectsRepository {
        final List<String> updates = new ArrayList<>();

        @Override
        public void updateMeshId(String biologicalObjectId, String meshId) {
            updates.add(biologicalObjectId + ":" + meshId);
        }
    }

    private static class RecordingQueueSender implements MeshQueueSender {
        BiologicalObject dispatched;

        @Override
        public void senderBiologicalObject(BiologicalObject biologicalObject) {
            this.dispatched = biologicalObject;
        }
    }

    private static class InMemoryMeshRepo implements MeshOntologyRepository {
        private final Optional<MeshInfo> byMeshUiResult;
        private final Optional<MeshInfo> byNameResult;
        String lastQueriedMeshUi;
        String lastQueriedName;

        InMemoryMeshRepo(Optional<MeshInfo> byMeshUiResult, Optional<MeshInfo> byNameResult) {
            this.byMeshUiResult = byMeshUiResult;
            this.byNameResult = byNameResult;
        }

        @Override
        public void save(MeshInfo meshInfo) {}

        @Override
        public Optional<MeshInfo> findByMeshId(String meshId) { return Optional.empty(); }

        @Override
        public Optional<MeshInfo> findByMeshUi(String meshUi) {
            this.lastQueriedMeshUi = meshUi;
            return byMeshUiResult;
        }

        @Override
        public Optional<MeshInfo> findByName(String name) {
            this.lastQueriedName = name;
            return byNameResult;
        }

        @Override
        public Optional<MeshInfo> findBySynonyms(List<String> synonyms) { return Optional.empty(); }

        @Override
        public Optional<MeshInfo> findBySynonymsCaseInsensitive(List<String> synonyms) { return Optional.empty(); }

        @Override
        public void updateCategories(String meshId, Map<String, Boolean> categories) {}

        @Override
        public void updateCategory(String meshId, String category, boolean isType) {}
    }
}
