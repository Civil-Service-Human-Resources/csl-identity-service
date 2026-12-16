package uk.gov.cabinetoffice.csl.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Data
@AllArgsConstructor
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class DomainsResponse implements Serializable {

    private List<Domain> domains = Collections.emptyList();

    @JsonProperty("_embedded")
    public void unpackEmbedded(Map<String, List<Domain>> embeddedDomains) {
        if (embeddedDomains != null && embeddedDomains.containsKey("domains")) {
            this.domains = embeddedDomains.get("domains");
        }
    }
}
