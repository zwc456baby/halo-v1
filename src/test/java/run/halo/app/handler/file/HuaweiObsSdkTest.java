package run.halo.app.handler.file;

import com.obs.services.internal.ObsProperties;
import com.obs.services.internal.RestConnectionService;
import com.obs.services.internal.ServiceException;
import com.obs.services.internal.trans.NewTransResult;
import com.obs.services.model.HttpMethodEnum;
import okhttp3.Request;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class HuaweiObsSdkTest {

    /**
     * See
     * <a href="https://github.com/halo-dev/halo/issues/1909">
     * https://github.com/halo-dev/halo/issues/1909
     * </a>
     * for more.
     */
    @Test
    void shouldSetUpConnectionCorrectly() {
        var connSvc = new RestConnectionService() {

            {
                // We have to initialize the obsProperties, or we will get a NPE while setting up
                // connection.
                obsProperties = new ObsProperties();
            }

            @Override
            public Request.Builder setupConnection(NewTransResult transResult, boolean isSecurity,
                boolean isPathStyle) throws ServiceException {
                return super.setupConnection(transResult, isSecurity, isPathStyle);
            }
        };
        var transResult = new NewTransResult();
        transResult.setHttpMethod(HttpMethodEnum.GET);
        transResult.setBucketName("fake-bucket-name");
        transResult.setObjectKey("fake-object-key");
        var builder = connSvc.setupConnection(transResult, false, false);
        Assertions.assertNotNull(builder);
    }

}
