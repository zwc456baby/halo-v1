package run.halo.app.model.entity.support;

import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.id.IdentityGenerator;
import run.halo.app.utils.ReflectionUtils;

/**
 * Identity id generator that also allows explicitly assigned identifiers, preserving Halo's
 * legacy behavior for data imports.
 */
public class CustomIdGenerator extends IdentityGenerator implements BeforeExecutionGenerator {

    @Override
    public boolean allowAssignedIdentifiers() {
        return true;
    }

    @Override
    public boolean generatedOnExecution() {
        return true;
    }

    @Override
    public boolean generatedOnExecution(Object entity, SharedSessionContractImplementor session) {
        return ReflectionUtils.getFieldValue("id", entity) == null;
    }

    @Override
    public Object generate(SharedSessionContractImplementor session, Object owner,
        Object currentValue, EventType eventType) {
        return currentValue;
    }
}
