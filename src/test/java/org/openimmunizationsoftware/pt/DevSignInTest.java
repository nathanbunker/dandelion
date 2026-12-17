package org.openimmunizationsoftware.pt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import javax.servlet.ServletContext;
import javax.servlet.http.HttpServletRequest;

import org.junit.After;
import org.junit.Test;

public class DevSignInTest {

  @After
  public void clearProperty() {
    System.clearProperty(DevSignIn.SETTING);
  }

  @Test
  public void localRequestWithSwitchOnIsAllowed() {
    assertTrue(DevSignIn.isAllowed(context("true"), request("127.0.0.1", null)));
    assertTrue(DevSignIn.isAllowed(context("TRUE"), request("0:0:0:0:0:0:0:1", null)));
    assertTrue(DevSignIn.isAllowed(context("true"), request("::1", null)));
  }

  @Test
  public void switchOffRefuses() {
    assertFalse(DevSignIn.isAllowed(context(null), request("127.0.0.1", null)));
    assertFalse(DevSignIn.isAllowed(context("false"), request("127.0.0.1", null)));
    assertFalse(DevSignIn.isAllowed(null, request("127.0.0.1", null)));
  }

  @Test
  public void systemPropertyTurnsItOn() {
    System.setProperty(DevSignIn.SETTING, "true");
    assertTrue(DevSignIn.isAllowed(context(null), request("127.0.0.1", null)));
  }

  @Test
  public void remoteOrProxiedRequestIsRefused() {
    assertFalse(DevSignIn.isAllowed(context("true"), request("192.168.1.20", null)));
    assertFalse(DevSignIn.isAllowed(context("true"), request("127.0.0.1", "203.0.113.5")));
    assertFalse(DevSignIn.isAllowed(context("true"), null));
  }

  private static ServletContext context(final String value) {
    return (ServletContext) Proxy.newProxyInstance(DevSignInTest.class.getClassLoader(),
        new Class<?>[] { ServletContext.class }, (proxy, method, args) -> {
          if (method.getName().equals("getInitParameter") && DevSignIn.SETTING.equals(args[0])) {
            return value;
          }
          return null;
        });
  }

  private static HttpServletRequest request(final String remoteAddr, String forwardedFor) {
    final Map<String, String> headers = new HashMap<String, String>();
    if (forwardedFor != null) {
      headers.put("X-Forwarded-For", forwardedFor);
    }
    return (HttpServletRequest) Proxy.newProxyInstance(DevSignInTest.class.getClassLoader(),
        new Class<?>[] { HttpServletRequest.class }, (proxy, method, args) -> {
          if (method.getName().equals("getRemoteAddr")) {
            return remoteAddr;
          }
          if (method.getName().equals("getHeader")) {
            return headers.get(args[0]);
          }
          return null;
        });
  }
}
