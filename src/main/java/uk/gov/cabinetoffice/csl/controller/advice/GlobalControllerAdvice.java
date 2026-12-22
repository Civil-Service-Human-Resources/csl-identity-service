package uk.gov.cabinetoffice.csl.controller.advice;

import org.springframework.core.env.Environment;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import uk.gov.cabinetoffice.csl.config.FrontendAssets.AssetCdnService;

@ControllerAdvice
public class GlobalControllerAdvice {
    private final Environment environment;
    private final AssetCdnService assetCdnService;

    public GlobalControllerAdvice(Environment environment, AssetCdnService assetCdnService) {
        this.environment = environment;
        this.assetCdnService = assetCdnService;
    }

    @ModelAttribute
    public void addGlobalAttributes(Model model) {
        boolean nsgFlag = Boolean.parseBoolean(environment.getProperty("NSG_FLAG", "false"));
        model.addAttribute("nsgFlag", nsgFlag);
        model.addAttribute("assetCdn", assetCdnService.getAssetCdn());
    }
}