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
import com.biopatternsg.infrastructure.external_services.dto.mesh.ESearchResult;
import com.biopatternsg.infrastructure.external_services.dto.mesh.ESummaryResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryMeshImplTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void getTermIdsCallsNcbiSearchInJsonModeAndReturnsIdList() {
        var client = new StubMeshHttpClient(
                new ESearchResult(new ESearchResult.ESearchData(List.of("68002784"))),
                null
        );
        var queryMesh = new QueryMeshImpl(client);

        List<String> ids = queryMesh.getTermIds("D002784");

        assertEquals(List.of("68002784"), ids);
        assertEquals("mesh", client.lastSearchDb);
        assertEquals("D002784", client.lastSearchTerm);
        assertEquals("json", client.lastSearchRetmode);
        assertEquals(1, client.lastSearchRetmax);
        assertEquals("biomed3", client.lastSearchTool);
    }

    @Test
    void getTermIdsReturnsEmptyListWhenClientReturnsNull() {
        var client = new StubMeshHttpClient(null, null);
        var queryMesh = new QueryMeshImpl(client);

        assertTrue(queryMesh.getTermIds("D002784").isEmpty());
    }

    @Test
    void getSummarySynonymsCallsNcbiSummaryInJsonModeAndMapsSummaryMesh() throws Exception {
        ESummaryResult response = objectMapper.readValue("""
                {
                  "result": {
                    "uids": ["68002784"],
                    "68002784": {
                      "ds_meshterms": ["Cholesterol", "Epicholesterol"],
                      "ds_idxlinks": [
                        { "parent": 68002782 },
                        { "parent": 68013261 },
                        { "parent": 68013261 }
                      ],
                      "ds_headingmappedtolist": ["68002776", "68008563"],
                      "ds_meshui": "D002784"
                    }
                  }
                }
                """, ESummaryResult.class);
        var client = new StubMeshHttpClient(null, response);
        var queryMesh = new QueryMeshImpl(client);

        SummaryMesh summary = queryMesh.getSummarySynonyms("68002784");

        assertEquals("mesh", client.lastSummaryDb);
        assertEquals("68002784", client.lastSummaryId);
        assertEquals("json", client.lastSummaryRetmode);
        assertEquals("D002784", summary.getMeshUi());
        assertEquals(Set.of("68002782", "68013261"), summary.getParents());
        assertEquals(Set.of("68002776", "68008563"), summary.getHeadingMappedToList());
        assertEquals(Set.of("Cholesterol", "Epicholesterol"), summary.getMeshSynonyms());
    }

    @Test
    void getSummarySynonymsReturnsEmptySummaryWhenClientReturnsNull() {
        var client = new StubMeshHttpClient(null, null);
        var queryMesh = new QueryMeshImpl(client);

        SummaryMesh summary = queryMesh.getSummarySynonyms("68002784");

        assertNull(summary.getMeshUi());
        assertTrue(summary.getParents().isEmpty());
        assertTrue(summary.getHeadingMappedToList().isEmpty());
        assertTrue(summary.getMeshSynonyms().isEmpty());
    }

    private static class StubMeshHttpClient implements MeshOntologyHttpClient {
        private final ESearchResult searchResponse;
        private final ESummaryResult summaryResponse;
        String lastSearchDb;
        String lastSearchTerm;
        String lastSearchRetmode;
        int lastSearchRetmax;
        String lastSearchTool;
        String lastSummaryDb;
        String lastSummaryId;
        String lastSummaryRetmode;

        StubMeshHttpClient(ESearchResult searchResponse, ESummaryResult summaryResponse) {
            this.searchResponse = searchResponse;
            this.summaryResponse = summaryResponse;
        }

        @Override
        public ESearchResult search(String db, String term, String retmode, int retmax, String tool) {
            this.lastSearchDb = db;
            this.lastSearchTerm = term;
            this.lastSearchRetmode = retmode;
            this.lastSearchRetmax = retmax;
            this.lastSearchTool = tool;
            return searchResponse;
        }

        @Override
        public ESummaryResult summary(String db, String id, String retmode) {
            this.lastSummaryDb = db;
            this.lastSummaryId = id;
            this.lastSummaryRetmode = retmode;
            return summaryResponse;
        }
    }
}
