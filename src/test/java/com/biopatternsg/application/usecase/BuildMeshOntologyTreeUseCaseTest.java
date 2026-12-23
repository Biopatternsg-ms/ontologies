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
import com.biopatternsg.domain.model.mesh.SummaryMesh;
import com.biopatternsg.domain.port.out.external_repositories.MeshOntologyExternalPort;
import com.biopatternsg.domain.port.out.repositories.BiologicalObjectsRepository;
import com.biopatternsg.domain.port.out.repositories.MeshOntologyRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildMeshOntologyTreeUseCaseTest {

    @Test
    void abortsWithoutExternalCallsWhenBiologicalObjectIsNullOrMissingValidMeshIdentifier() {
        var meshService = new StubMeshOntologyExternalPort(Map.of(), Map.of());
        var repo = new InMemoryMeshRepo();
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(null);
        useCase.execute(BiologicalObject.builder()
                .id("bio-1")
                .name("Cholesterol")
                .identifiers(List.of("HGNC:11998", "MESH:", "MESH:   "))
                .build());

        assertEquals(0, meshService.getMeshTermIdsCalls);
        assertEquals(0, meshService.getSummarySynonymsCalls);
        assertTrue(repo.saved.isEmpty());
        assertTrue(bioService.updates.isEmpty());
    }

    @Test
    void skipsExternalLookupWhenMeshUiAlreadyExistsAndUpdatesBiologicalObject() {
        var meshService = new StubMeshOntologyExternalPort(Map.of(), Map.of());
        var repo = new InMemoryMeshRepo();
        repo.save(MeshInfo.builder().meshId("68002784").meshUi("D002784").name("Cholesterol").build());
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-10")
                .name("Cholesterol")
                .identifiers(List.of("HGNC:11998", "MESH:D002784"))
                .build());

        assertEquals(0, meshService.getMeshTermIdsCalls);
        assertEquals(0, meshService.getSummarySynonymsCalls);
        assertEquals(1, repo.saved.size());
        assertEquals(List.of("bio-10:68002784"), bioService.updates);
    }

    @Test
    void abortsSafelyWhenNcbiSearchReturnsEmptyIdList() {
        var meshService = new StubMeshOntologyExternalPort(Map.of("D999999", List.of()), Map.of());
        var repo = new InMemoryMeshRepo();
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-20")
                .name("Unknown")
                .identifiers(List.of("MESH:D999999"))
                .build());

        assertEquals(1, meshService.getMeshTermIdsCalls);
        assertEquals(0, meshService.getSummarySynonymsCalls);
        assertTrue(repo.saved.isEmpty());
        assertTrue(bioService.updates.isEmpty());
    }

    @Test
    void updatesBiologicalObjectWithoutDuplicatingWhenResolvedUidAlreadyExists() {
        var meshService = new StubMeshOntologyExternalPort(Map.of("D002784", List.of("68002784")), Map.of());
        var repo = new InMemoryMeshRepo();
        repo.save(MeshInfo.builder().meshId("68002784").name("Cholesterol").build());
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-30")
                .name("Cholesterol")
                .identifiers(List.of("MESH:D002784"))
                .build());

        assertEquals(1, meshService.getMeshTermIdsCalls);
        assertEquals(0, meshService.getSummarySynonymsCalls);
        assertEquals(1, repo.saved.size());
        assertEquals(List.of("bio-30:68002784"), bioService.updates);
    }

    @Test
    void persistsRootAndMissingAncestorsWithMeshUiAndSkipsExistingAncestors() {
        Map<String, List<String>> searchResults = Map.of("D002784", List.of("68002784"));
        Map<String, SummaryMesh> summaries = Map.of(
                "68002784", SummaryMesh.builder()
                        .meshUi("D002784")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Cholesterol", "Epicholesterol")))
                        .parents(new LinkedHashSet<>(List.of("68002782", "68013261")))
                        .build(),
                "68002782", SummaryMesh.builder()
                        .meshUi("D002782")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Cholestenes", "Cholestene")))
                        .parents(Set.of())
                        .build()
        );
        var meshService = new StubMeshOntologyExternalPort(searchResults, summaries);
        var repo = new InMemoryMeshRepo();
        repo.save(MeshInfo.builder().meshId("68013261").meshUi("D013261").name("Sterols").build());
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-40")
                .name("Cholesterol")
                .identifiers(List.of("HGNC:11998", "MESH:D002784"))
                .build());

        assertEquals(1, meshService.getMeshTermIdsCalls);
        assertEquals(2, meshService.getSummarySynonymsCalls);
        assertEquals(List.of("bio-40:68002784"), bioService.updates);

        MeshInfo root = repo.findByMeshId("68002784").orElseThrow();
        assertEquals("D002784", root.getMeshUi());
        assertEquals("Cholesterol", root.getName());
        assertEquals(List.of("Cholesterol", "Epicholesterol"), root.getSynonyms());
        assertEquals(List.of("68002782", "68013261"), root.getParents());

        MeshInfo ancestor = repo.findByMeshId("68002782").orElseThrow();
        assertEquals("D002782", ancestor.getMeshUi());
        assertEquals("Cholestenes", ancestor.getName());
        assertEquals(List.of("Cholestene"), ancestor.getSynonyms());
        assertTrue(ancestor.getParents().isEmpty());
    }

    @Test
    void persistsSupplementalConceptRecordWithEmptyParentsAndNameFallback() {
        Map<String, List<String>> searchResults = Map.of("C553219", List.of("67553219"));
        Map<String, SummaryMesh> summaries = Map.of(
                "67553219", SummaryMesh.builder()
                        .meshUi(null)
                        .meshSynonyms(Set.of())
                        .parents(Set.of())
                        .build()
        );
        var meshService = new StubMeshOntologyExternalPort(searchResults, summaries);
        var repo = new InMemoryMeshRepo();
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-50")
                .identifiers(List.of("mesh:C553219"))
                .build());

        MeshInfo saved = repo.findByMeshId("67553219").orElseThrow();
        assertEquals("C553219", saved.getMeshUi());
        assertEquals("67553219", saved.getName());
        assertTrue(saved.getParents().isEmpty());
        assertTrue(saved.getSynonyms().isEmpty());
        assertEquals(List.of("bio-50:67553219"), bioService.updates);
    }

    @Test
    void usesHeadingMappedToListAsRootParentsWhenPresentAndTraversesThem() {
        Map<String, List<String>> searchResults = Map.of("D013261", List.of("68013261"));
        Map<String, SummaryMesh> summaries = Map.of(
                "68013261", SummaryMesh.builder()
                        .meshUi("D013261")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Sterols", "Sterol")))
                        .headingMappedToList(new LinkedHashSet<>(List.of("68002776", "68008563")))
                        .parents(new LinkedHashSet<>(List.of("99999999")))
                        .build(),
                "68002776", SummaryMesh.builder()
                        .meshUi("D002776")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Cholestanes")))
                        .parents(Set.of())
                        .build(),
                "68008563", SummaryMesh.builder()
                        .meshUi("D008563")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Lipids")))
                        .parents(Set.of())
                        .build()
        );
        var meshService = new StubMeshOntologyExternalPort(searchResults, summaries);
        var repo = new InMemoryMeshRepo();
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-60")
                .name("Sterols")
                .identifiers(List.of("MESH:D013261"))
                .build());

        MeshInfo root = repo.findByMeshId("68013261").orElseThrow();
        assertEquals(List.of("68002776", "68008563"), root.getParents());
        assertTrue(repo.findByMeshId("68002776").isPresent());
        assertTrue(repo.findByMeshId("68008563").isPresent());
        assertTrue(repo.findByMeshId("99999999").isEmpty());
    }

    @Test
    void fallsBackToIdxLinksParentsWhenHeadingMappedToListIsEmptyOrNull() {
        Map<String, List<String>> searchResults = Map.of("D002784", List.of("68002784"));
        Map<String, SummaryMesh> summaries = Map.of(
                "68002784", SummaryMesh.builder()
                        .meshUi("D002784")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Cholesterol")))
                        .headingMappedToList(Set.of())
                        .parents(new LinkedHashSet<>(List.of("68002782")))
                        .build(),
                "68002782", SummaryMesh.builder()
                        .meshUi("D002782")
                        .meshSynonyms(new LinkedHashSet<>(List.of("Cholestenes")))
                        .parents(Set.of())
                        .build()
        );
        var meshService = new StubMeshOntologyExternalPort(searchResults, summaries);
        var repo = new InMemoryMeshRepo();
        var bioService = new SpyBiologicalObjectsRepository();
        var useCase = new BuildMeshOntologyTreeUseCase(meshService, repo, bioService);

        useCase.execute(BiologicalObject.builder()
                .id("bio-70")
                .name("Cholesterol")
                .identifiers(List.of("MESH:D002784"))
                .build());

        MeshInfo root = repo.findByMeshId("68002784").orElseThrow();
        assertEquals(List.of("68002782"), root.getParents());
        assertTrue(repo.findByMeshId("68002782").isPresent());
    }

    private static class SpyBiologicalObjectsRepository implements BiologicalObjectsRepository {
        final List<String> updates = new ArrayList<>();

        @Override
        public void updateMeshId(String biologicalObjectId, String meshId) {
            updates.add(biologicalObjectId + ":" + meshId);
        }
    }

    private static class StubMeshOntologyExternalPort implements MeshOntologyExternalPort {
        private final Map<String, List<String>> searchResults;
        private final Map<String, SummaryMesh> summaries;
        int getMeshTermIdsCalls = 0;
        int getSummarySynonymsCalls = 0;

        StubMeshOntologyExternalPort(Map<String, List<String>> searchResults, Map<String, SummaryMesh> summaries) {
            this.searchResults = searchResults;
            this.summaries = summaries;
        }

        @Override
        public List<String> getTermIds(String meshUi) {
            getMeshTermIdsCalls++;
            return searchResults.getOrDefault(meshUi, List.of());
        }

        @Override
        public SummaryMesh getSummarySynonyms(String meshTermId) {
            getSummarySynonymsCalls++;
            return summaries.getOrDefault(meshTermId,
                    SummaryMesh.builder().parents(Set.of()).meshSynonyms(Set.of()).build());
        }
    }

    private static class InMemoryMeshRepo implements MeshOntologyRepository {
        final List<MeshInfo> saved = new ArrayList<>();
        private final Map<String, MeshInfo> byMeshId = new HashMap<>();
        private final Map<String, MeshInfo> byMeshUi = new HashMap<>();

        @Override
        public void save(MeshInfo meshInfo) {
            saved.add(meshInfo);
            if (meshInfo.getMeshId() != null) {
                byMeshId.put(meshInfo.getMeshId(), meshInfo);
            }
            if (meshInfo.getMeshUi() != null) {
                byMeshUi.put(meshInfo.getMeshUi(), meshInfo);
            }
        }

        @Override
        public Optional<MeshInfo> findByMeshId(String meshId) {
            return Optional.ofNullable(byMeshId.get(meshId));
        }

        @Override
        public Optional<MeshInfo> findByMeshUi(String meshUi) {
            return Optional.ofNullable(byMeshUi.get(meshUi));
        }

        @Override
        public Optional<MeshInfo> findByName(String name) {
            return Optional.empty();
        }

        @Override
        public Optional<MeshInfo> findBySynonyms(List<String> synonyms) {
            return Optional.empty();
        }

        @Override
        public Optional<MeshInfo> findBySynonymsCaseInsensitive(List<String> synonyms) {
            return Optional.empty();
        }

        @Override
        public void updateCategories(String meshId, Map<String, Boolean> categories) {
        }

        @Override
        public void updateCategory(String meshId, String category, boolean isType) {
        }
    }
}
