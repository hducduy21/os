package com.fis.OS.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Request payload for admin to set the quoted price on a project.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
public class SetPriceRequest {

    private BigDecimal price;
}
