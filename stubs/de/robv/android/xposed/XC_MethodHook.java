package de.robv.android.xposed;
public abstract class XC_MethodHook {
  public static class MethodHookParam {
    public Object thisObject;
    public Object[] args; private Object result;
    public Object getResult(){return result;}
    public void setResult(Object r){result=r;}
    public Throwable getThrowable(){return null;}
    public boolean hasThrowable(){return false;}
  }
  public static class Unhook {}
  protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}
  protected void afterHookedMethod(MethodHookParam param) throws Throwable {}
}
