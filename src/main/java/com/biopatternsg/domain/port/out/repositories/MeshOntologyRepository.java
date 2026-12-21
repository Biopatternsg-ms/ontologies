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
package com.biopatternsg.domain.port.out.repositories;

import com.biopatternsg.domain.model.mesh.MeshInfo;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface MeshOntologyRepository {
    void save(MeshInfo meshInfo);
    Optional<MeshInfo> findByMeshId(String meshId);
    Optional<MeshInfo> findByMeshUi(String meshUi);
    Optional<MeshInfo> findByName(String name);
    Optional<MeshInfo> findBySynonyms(List<String> synonyms);
    Optional<MeshInfo> findBySynonymsCaseInsensitive(List<String> synonyms);
    void updateCategories(String meshId, Map<String, Boolean> categories);
    void updateCategory(String meshId, String category, boolean isType);
}
