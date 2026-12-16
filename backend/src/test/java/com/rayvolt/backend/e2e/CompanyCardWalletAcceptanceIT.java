package com.rayvolt.backend.e2e;

import io.cucumber.junit.platform.engine.Constants;
import org.junit.jupiter.api.Tag;
import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features/company_card_wallet.feature")
@ConfigurationParameter(key = Constants.GLUE_PROPERTY_NAME, value = "com.rayvolt.backend.e2e")
@ConfigurationParameter(key = Constants.FILTER_TAGS_PROPERTY_NAME, value = "@PT-56")
@Tag("PT-56")
public class CompanyCardWalletAcceptanceIT {
}
