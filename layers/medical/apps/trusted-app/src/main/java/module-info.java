module com.medcenter.trustedapp {
    requires javafx.controls;
    requires java.net.http;
    requires jdk.httpserver;
    requires java.desktop;
    requires tools.jackson.databind;
    exports com.medical.trustedapp;
}
