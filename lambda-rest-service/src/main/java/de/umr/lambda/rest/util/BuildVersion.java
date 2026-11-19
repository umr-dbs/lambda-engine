package de.umr.lambda.rest.util;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;

@Data
@AllArgsConstructor
public class BuildVersion {

    @NonNull
    private final String buildVersion;

    @NonNull
    private final String commitId;

    @NonNull
    private final String branch;

}
