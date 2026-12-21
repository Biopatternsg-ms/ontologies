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

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class MeshIdentifierResolver {

    private static final String MESH_PREFIX = "MESH:";

    private MeshIdentifierResolver() {
    }

    public static Optional<String> extractMeshUi(BiologicalObject biologicalObject) {
        if (biologicalObject == null) {
            return Optional.empty();
        }
        List<String> identifiers = biologicalObject.getIdentifiers();
        if (identifiers == null || identifiers.isEmpty()) {
            return Optional.empty();
        }
        return identifiers.stream()
                .filter(Objects::nonNull)
                .map(MeshIdentifierResolver::parseMeshCode)
                .flatMap(Optional::stream)
                .findFirst();
    }

    private static Optional<String> parseMeshCode(String rawIdentifier) {
        String trimmed = rawIdentifier.trim();
        if (trimmed.length() <= MESH_PREFIX.length()) {
            return Optional.empty();
        }
        if (!trimmed.substring(0, MESH_PREFIX.length()).toUpperCase(Locale.ROOT).equals(MESH_PREFIX)) {
            return Optional.empty();
        }
        String code = trimmed.substring(MESH_PREFIX.length()).trim();
        return code.isEmpty() ? Optional.empty() : Optional.of(code);
    }
}
