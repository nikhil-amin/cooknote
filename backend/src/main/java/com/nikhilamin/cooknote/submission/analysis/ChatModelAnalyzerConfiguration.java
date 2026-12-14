package com.nikhilamin.cooknote.submission.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Builds the analyzer, only when {@code COOKNOTE_ANALYZER} names a provider (013 research R1, R3,
 * R8, 014 research R1). Otherwise no provider client and no analyzer exist, and nothing can leave
 * the machine.
 */
@Configuration(proxyBeanMethods = false)
@Conditional(ChatModelAnalyzerConfiguration.LiveProvider.class)
public class ChatModelAnalyzerConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ChatModelAnalyzerConfiguration.class);

    static class LiveProvider implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return !AnalyzerDefaults.NOT_CONFIGURED.equals(context.getEnvironment()
                    .getProperty(AnalyzerDefaults.PROVIDER_PROPERTY, AnalyzerDefaults.NOT_CONFIGURED));
        }
    }

    @Bean
    ChatModelRecipeAnalyzer chatModelRecipeAnalyzer(AiProperties ai, ObjectProvider<ChatModel> models) {
        ChatModel model = models.getIfAvailable();
        if (model == null) {
            String id = ai.provider();
            throw new IllegalStateException("spring.ai.model.chat is '" + id + "' but no Spring AI chat model '" + id
                    + "' is on the classpath: add " + ChatProvider.of(id).starter() + " to backend/pom.xml");
        }
        var analyzer = new ChatModelRecipeAnalyzer(model, ai);
        log.info(
                "Recipe analyzer: {} (model {}, {}, budget US${} per month)",
                ai.provider(),
                analyzer.info().model(),
                ai.local() ? "local" : "notice \"" + ai.providerName() + "\"",
                ai.monthlyBudgetUsd().toPlainString());
        if (!ai.local()
                && ai.inputPricePerMtok().signum() == 0
                && ai.outputPricePerMtok().signum() == 0) {
            log.warn(
                    "AI prices are 0: the monthly budget does not limit spending for {}. Set "
                            + "COOKNOTE_AI_INPUT_PRICE_PER_MTOK and COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK.",
                    ai.providerName());
        }
        return analyzer;
    }
}
