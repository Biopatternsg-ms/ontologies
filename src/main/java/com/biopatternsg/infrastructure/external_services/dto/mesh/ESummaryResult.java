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
package com.biopatternsg.infrastructure.external_services.dto.mesh;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ESummaryResult(JsonNode result) {

    public Set<String> extractMeshTerms(String meshTermId) {
        JsonNode termNode = findTermNode(meshTermId);
        if (termNode == null) {
            return Collections.emptySet();
        }
        JsonNode termsNode = termNode.get("ds_meshterms");
        if (termsNode == null || !termsNode.isArray()) {
            return Collections.emptySet();
        }
        Set<String> terms = new LinkedHashSet<>();
        for (JsonNode term : termsNode) {
            if (term != null && !term.isNull()) {
                String text = term.asText("").trim();
                if (!text.isEmpty()) {
                    terms.add(text);
                }
            }
        }
        return terms;
    }

    public Set<String> extractParents(String meshTermId) {
        JsonNode termNode = findTermNode(meshTermId);
        if (termNode == null) {
            return Collections.emptySet();
        }
        JsonNode idxLinksNode = termNode.get("ds_idxlinks");
        if (idxLinksNode == null || !idxLinksNode.isArray()) {
            return Collections.emptySet();
        }
        Set<String> parents = new LinkedHashSet<>();
        for (JsonNode link : idxLinksNode) {
            if (link == null || link.isNull()) {
                continue;
            }
            JsonNode parentNode = link.get("parent");
            if (parentNode == null || parentNode.isNull()) {
                continue;
            }
            String parentId = parentNode.asText("").trim();
            if (!parentId.isEmpty() && !"0".equals(parentId)) {
                parents.add(parentId);
            }
        }
        return parents;
    }

    public Set<String> extractHeadingMappedToList(String meshTermId) {
        JsonNode termNode = findTermNode(meshTermId);
        if (termNode == null) {
            return Collections.emptySet();
        }
        JsonNode headingMappedNode = termNode.get("ds_headingmappedtolist");
        if (headingMappedNode == null || !headingMappedNode.isArray()) {
            return Collections.emptySet();
        }
        Set<String> mappedParents = new LinkedHashSet<>();
        for (JsonNode entry : headingMappedNode) {
            if (entry == null || entry.isNull()) {
                continue;
            }
            String parentId = entry.asText("").trim();
            if (!parentId.isEmpty() && !"0".equals(parentId)) {
                mappedParents.add(parentId);
            }
        }
        return mappedParents;
    }

    public String extractMeshUi(String meshTermId) {
        JsonNode termNode = findTermNode(meshTermId);
        if (termNode == null) {
            return null;
        }
        JsonNode meshUiNode = termNode.get("ds_meshui");
        if (meshUiNode == null || meshUiNode.isNull()) {
            return null;
        }
        String value = meshUiNode.asText("").trim();
        return value.isEmpty() ? null : value;
    }

    private JsonNode findTermNode(String meshTermId) {
        if (result == null || !result.isObject() || meshTermId == null || meshTermId.isBlank()) {
            return null;
        }
        JsonNode node = result.get(meshTermId);
        return (node != null && node.isObject()) ? node : null;
    }
}
