package org.openimmunizationsoftware.pt;

import javax.servlet.ServletContext;
import javax.servlet.http.HttpServletRequest;

/**
 * Password-free sign-in for a local development machine. It is offered only when the
 * {@value #SETTING} switch is set to true outside the database (a Tomcat context parameter, a
 * Java system property, or the DANDELION_DEV_SIGNIN environment variable) and the request comes
 * straight from localhost. The database is not used for the switch because the local database is
 * a copy of production's.
 */
public final class DevSignIn {

  public static final String SETTING = "dandelion.devSignIn";
  public static final String ENV_SETTING = "DANDELION_DEV_SIGNIN";

  private DevSignIn() {
  }

  public static boolean isAllowed(ServletContext servletContext, HttpServletRequest request) {
    return isSwitchedOn(servletContext) && isLocalRequest(request);
  }

  static boolean isSwitchedOn(ServletContext servletContext) {
    String value = servletContext == null ? null : servletContext.getInitParameter(SETTING);
    if (value == null) {
      value = System.getProperty(SETTING);
    }
    if (value == null) {
      value = System.getenv(ENV_SETTING);
    }
    return value != null && value.trim().equalsIgnoreCase("true");
  }

  /**
   * True only for a request made on this machine that did not pass through a proxy: a proxy on the
   * same host would make every outside request look local.
   */
  static boolean isLocalRequest(HttpServletRequest request) {
    if (request == null) {
      return false;
    }
    if (request.getHeader("X-Forwarded-For") != null || request.getHeader("Forwarded") != null
        || request.getHeader("X-Real-IP") != null) {
      return false;
    }
    String remoteAddr = request.getRemoteAddr();
    return "127.0.0.1".equals(remoteAddr) || "::1".equals(remoteAddr)
        || "0:0:0:0:0:0:0:1".equals(remoteAddr);
  }
}
