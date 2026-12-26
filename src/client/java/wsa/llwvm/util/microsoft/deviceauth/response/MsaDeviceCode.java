package wsa.llwvm.util.microsoft.deviceauth.response;

public record MsaDeviceCode(String userCode, String deviceCode, String verificationUri, long interval, long expiresIn) {
   public boolean isExpired() {
      return this.expiresIn < System.currentTimeMillis();
   }
}
