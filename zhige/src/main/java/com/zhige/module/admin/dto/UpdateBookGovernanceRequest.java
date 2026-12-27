package com.zhige.module.admin.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateBookGovernanceRequest {

    @JsonProperty("isFeatured")
    private Boolean isFeatured;

    private String auditStatus;
}
