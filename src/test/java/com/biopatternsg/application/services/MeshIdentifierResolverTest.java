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
package com.biopatternsg.application.services;

import com.biopatternsg.domain.model.mesh.BiologicalObject;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeshIdentifierResolverTest {

    @Test
    void extractsMeshUiFromMixedIdentifiers() {
        BiologicalObject biologicalObject = BiologicalObject.builder()
                .id("bio-1")
                .identifiers(List.of("HGNC:11998", "MESH:D002784", "UNIPROT:P04637"))
                .build();

        assertEquals(Optional.of("D002784"), MeshIdentifierResolver.extractMeshUi(biologicalObject));
    }

    @Test
    void extractsMeshUiCaseInsensitivelyAndTrimmed() {
        BiologicalObject biologicalObject = BiologicalObject.builder()
                .id("bio-2")
                .identifiers(List.of("  mesh: C553219  "))
                .build();

        assertEquals(Optional.of("C553219"), MeshIdentifierResolver.extractMeshUi(biologicalObject));
    }

    @Test
    void skipsMalformedMeshEntriesAndFindsSubsequentValidCode() {
        BiologicalObject biologicalObject = BiologicalObject.builder()
                .id("bio-3")
                .identifiers(Arrays.asList(null, "MESH:", "MESH:   ", "GO:0005634", "MESH:C553219"))
                .build();

        assertEquals(Optional.of("C553219"), MeshIdentifierResolver.extractMeshUi(biologicalObject));
    }

    @Test
    void returnsEmptyWhenObjectOrIdentifiersMissingOrInvalid() {
        assertTrue(MeshIdentifierResolver.extractMeshUi(null).isEmpty());
        assertTrue(MeshIdentifierResolver.extractMeshUi(BiologicalObject.builder().build()).isEmpty());
        assertTrue(MeshIdentifierResolver.extractMeshUi(
                BiologicalObject.builder().identifiers(List.of()).build()).isEmpty());
        assertTrue(MeshIdentifierResolver.extractMeshUi(
                BiologicalObject.builder().identifiers(List.of("HGNC:11998", "MESH:", "MESH:   ")).build()).isEmpty());
    }
}
