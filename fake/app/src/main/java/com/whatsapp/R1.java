package com.whatsapp;
import android.app.*; import android.content.*; import android.util.Log;
public class R1 extends BroadcastReceiver {
 public void onReceive(Context c, Intent i){ String k=i.getAction(); if(k.equals("END")||k.equals("ANSWER")){ Log.i("FAKE",k+" "+c.getPackageName()+" "+i.getStringExtra("k")); c.getSystemService(NotificationManager.class).cancel(i.getStringExtra("k").hashCode()); if(com.whatsapp.voipcalling.VoipActivityV2.me!=null) com.whatsapp.voipcalling.VoipActivityV2.me.finish(); } else post(c,k); }
 static PendingIntent p(Context c,String a,String k){ return PendingIntent.getBroadcast(c,(a+k).hashCode(),new Intent(c,R1.class).setAction(a).putExtra("k",k),PendingIntent.FLAG_IMMUTABLE); }
 public static void post(Context c,String k){ NotificationManager m=c.getSystemService(NotificationManager.class); m.createNotificationChannel(new NotificationChannel("c","c",NotificationManager.IMPORTANCE_HIGH));
  Notification.Builder b=new Notification.Builder(c,"c").setSmallIcon(android.R.drawable.ic_menu_call).setContentTitle("T-"+k).setContentText("text");
  PendingIntent full=PendingIntent.getActivity(c,9,new Intent(c,com.whatsapp.voipcalling.VoipActivityV2.class),PendingIntent.FLAG_IMMUTABLE); Person q=new Person.Builder().setName("Moshe").build();
  if(k.equals("style")) b.setCategory("call").setOngoing(true).setFullScreenIntent(full,true).setStyle(Notification.CallStyle.forIncomingCall(q,p(c,"END",k),p(c,"ANSWER",k)));
  if(k.equals("old")) b.setCategory("call").setOngoing(true).setFullScreenIntent(full,true).addAction(new Notification.Action.Builder(null,"דחייה",p(c,"END",k)).build()).addAction(new Notification.Action.Builder(null,"מענה",p(c,"ANSWER",k)).build());
  if(k.equals("out")) b.setCategory("call").setOngoing(true).addAction(new Notification.Action.Builder(null,"ניתוק",p(c,"END",k)).build());
  if(k.equals("fixed")) b.setOngoing(true);
  m.notify(k.hashCode(),b.build()); Log.i("FAKE","POST "+k); } }
