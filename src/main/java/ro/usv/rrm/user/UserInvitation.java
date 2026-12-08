package ro.usv.rrm.user;

record UserInvitation(long userId, String email, String temporaryPassword) {

  @Override
  public String toString() {
    return "UserInvitation[userId=" + userId + "]";
  }
}
