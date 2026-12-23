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
package com.biopatternsg.infrastructure.external_services.impl;

import com.biopatternsg.domain.model.mesh.SummaryMesh;
import com.biopatternsg.infrastructure.clients.external_clients.MeshOntologyHttpClient;
import com.biopatternsg.infrastructure.external_services.QueryMesh;
import com.biopatternsg.infrastructure.external_services.dto.mesh.ESearchResult;
import com.biopatternsg.infrastructure.external_services.dto.mesh.ESummaryResult;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.util.Collections;
import java.util.List;

@Slf4j
@ApplicationScoped
public class QueryMeshImpl implements QueryMesh {

    private static final String MESH_DB = "mesh";
    private static final String RETMODE_JSON = "json";
    private static final int ESEARCH_RETMAX = 1;
    private static final String NCBI_TOOL = "biomed3";
    private static final long THROTTLE_MILLIS = 500L;

    private final MeshOntologyHttpClient meshHttpClient;

    public QueryMeshImpl(@RestClient MeshOntologyHttpClient meshHttpClient) {
        this.meshHttpClient = meshHttpClient;
    }

    @Override
    public List<String> getTermIds(String meshUi) {
        throttleRequest();
        ESearchResult result = meshHttpClient.search(
                MESH_DB,
                meshUi,
                RETMODE_JSON,
                ESEARCH_RETMAX,
                NCBI_TOOL
        );
        return result == null ? List.of() : result.getIdList();
    }

    @Override
    public SummaryMesh getSummarySynonyms(String meshTermId) {
        throttleRequest();
        ESummaryResult result = meshHttpClient.summary(MESH_DB, meshTermId, RETMODE_JSON);
        if (result == null) {
            return SummaryMesh.builder()
                    .parents(Collections.emptySet())
                    .headingMappedToList(Collections.emptySet())
                    .meshSynonyms(Collections.emptySet())
                    .build();
        }
        return SummaryMesh.builder()
                .meshUi(result.extractMeshUi(meshTermId))
                .parents(result.extractParents(meshTermId))
                .headingMappedToList(result.extractHeadingMappedToList(meshTermId))
                .meshSynonyms(result.extractMeshTerms(meshTermId))
                .build();
    }

    private void throttleRequest() {
        try {
            Thread.sleep(THROTTLE_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while throttling NCBI MeSH request", e);
        }
    }
}
