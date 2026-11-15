package com.innowise.userservice.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CardStatusRequest {
    @NotNull
    private Boolean active;
}
