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
package com.biopatternsg.infrastructure.adapters.in.restcontrollers;

import com.biopatternsg.domain.model.mesh.MeshCategory;
import com.biopatternsg.domain.port.in.CheckMeshTermType;
import com.biopatternsg.domain.port.in.SearchMeshIdBySynonyms;
import com.biopatternsg.infrastructure.dtos.BuildMeshTreeRequest;
import com.biopatternsg.infrastructure.dtos.CheckAllMeshTypesRequest;
import com.biopatternsg.infrastructure.dtos.CheckAllMeshTypesResponse;
import com.biopatternsg.infrastructure.dtos.CheckMeshTypeRequest;
import com.biopatternsg.infrastructure.dtos.CheckMeshTypeResponse;
import com.biopatternsg.infrastructure.dtos.MeshIdResponse;
import com.biopatternsg.infrastructure.dtos.MessageResponse;
import com.biopatternsg.infrastructure.dtos.SearchMeshIdRequest;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class MeshOntologyControllerTest {

    private CheckMeshTermType createCheckTypePort(boolean executeResult) {
        return new CheckMeshTermType() {
            @Override
            public boolean execute(String meshId, MeshCategory targetType) {
                return executeResult;
            }

            @Override
            public Map<MeshCategory, Boolean> executeAll(String meshId) {
                return Map.of();
            }
        };
    }

    @Test
    void shouldReturn200AndMeshIdWhenMatchFound() {
        SearchMeshIdBySynonyms searchPort = synonyms -> Optional.of("D002784");
        CheckMeshTermType checkTypePort = createCheckTypePort(true);
        MeshOntologyController controller = new MeshOntologyController(obj -> {}, searchPort, checkTypePort, Runnable::run);

        SearchMeshIdRequest request = new SearchMeshIdRequest(List.of("cholesterol", "cyp7a1"));
        Response response = controller.searchMeshId(request);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertNotNull(response.getEntity());
        assertTrue(response.getEntity() instanceof MeshIdResponse);
        assertEquals("D002784", ((MeshIdResponse) response.getEntity()).meshId());
    }

    @Test
    void shouldReturn404WhenNoMatchFound() {
        SearchMeshIdBySynonyms searchPort = synonyms -> Optional.empty();
        CheckMeshTermType checkTypePort = createCheckTypePort(false);
        MeshOntologyController controller = new MeshOntologyController(obj -> {}, searchPort, checkTypePort, Runnable::run);

        SearchMeshIdRequest request = new SearchMeshIdRequest(List.of("unknown_term"));
        Response response = controller.searchMeshId(request);

        assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
        assertEquals(new MessageResponse("MeSH term not found for provided synonyms"), response.getEntity());
    }

    @Test
    void shouldReturn202WithMessageResponseWhenBuildTreeMeshIsCalled() {
        MeshOntologyController controller = new MeshOntologyController(obj -> {}, synonyms -> Optional.empty(), createCheckTypePort(false), Runnable::run);

        BuildMeshTreeRequest request = new BuildMeshTreeRequest(
                "1", "TP53", "TP53", "HGNC:11998", "P04637", List.of("p53"), List.of("MESH:D016159")
        );
        Response response = controller.buildTreeMesh(request);

        assertEquals(Response.Status.ACCEPTED.getStatusCode(), response.getStatus());
        assertEquals(new MessageResponse("Building mesh tree"), response.getEntity());
    }

    @Test
    void shouldReturn200WithIsTypeTrueWhenCheckTypeIsTrue() {
        SearchMeshIdBySynonyms searchPort = synonyms -> Optional.empty();
        CheckMeshTermType checkTypePort = createCheckTypePort(true);
        MeshOntologyController controller = new MeshOntologyController(obj -> {}, searchPort, checkTypePort, Runnable::run);

        CheckMeshTypeRequest request = new CheckMeshTypeRequest("D007371", MeshCategory.LIGAND);
        Response response = controller.checkType(request);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertNotNull(response.getEntity());
        assertTrue(response.getEntity() instanceof CheckMeshTypeResponse);
        CheckMeshTypeResponse entity = (CheckMeshTypeResponse) response.getEntity();
        assertEquals("D007371", entity.meshId());
        assertEquals(MeshCategory.LIGAND, entity.type());
        assertTrue(entity.isType());
    }

    @Test
    void shouldReturn200WithIsTypeFalseWhenCheckTypeIsFalse() {
        SearchMeshIdBySynonyms searchPort = synonyms -> Optional.empty();
        CheckMeshTermType checkTypePort = createCheckTypePort(false);
        MeshOntologyController controller = new MeshOntologyController(obj -> {}, searchPort, checkTypePort, Runnable::run);

        CheckMeshTypeRequest request = new CheckMeshTypeRequest("D002784", MeshCategory.LIGAND);
        Response response = controller.checkType(request);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertNotNull(response.getEntity());
        assertTrue(response.getEntity() instanceof CheckMeshTypeResponse);
        CheckMeshTypeResponse entity = (CheckMeshTypeResponse) response.getEntity();
        assertEquals("D002784", entity.meshId());
        assertEquals(MeshCategory.LIGAND, entity.type());
        assertFalse(entity.isType());
    }

    @Test
    void shouldReturn200WithAllCategoriesWhenCheckAllTypesIsCalled() {
        SearchMeshIdBySynonyms searchPort = synonyms -> Optional.empty();
        CheckMeshTermType checkTypePort = new CheckMeshTermType() {
            @Override
            public boolean execute(String meshId, MeshCategory targetType) {
                return targetType == MeshCategory.ENZYME;
            }

            @Override
            public Map<MeshCategory, Boolean> executeAll(String meshId) {
                return Map.of(
                        MeshCategory.ENZYME, true,
                        MeshCategory.PROTEIN, true,
                        MeshCategory.RECEPTOR, false,
                        MeshCategory.LIGAND, false,
                        MeshCategory.TRANSCRIPTION_FACTOR, false,
                        MeshCategory.ADAPTOR_PROTEIN, false
                );
            }
        };
        MeshOntologyController controller = new MeshOntologyController(obj -> {}, searchPort, checkTypePort, Runnable::run);

        CheckAllMeshTypesRequest request = new CheckAllMeshTypesRequest("D002785");
        Response response = controller.checkAllTypes(request);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertNotNull(response.getEntity());
        assertTrue(response.getEntity() instanceof CheckAllMeshTypesResponse);
        CheckAllMeshTypesResponse entity = (CheckAllMeshTypesResponse) response.getEntity();
        assertEquals("D002785", entity.meshId());
        assertEquals(6, entity.categories().size());
        assertTrue(entity.categories().get(MeshCategory.ENZYME));
        assertFalse(entity.categories().get(MeshCategory.RECEPTOR));
    }
}
