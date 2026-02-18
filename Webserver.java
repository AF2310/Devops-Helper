import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class Webserver {
  public static void main(String[] args){
    if (args.length != 1) {
      System.err.println(" java WebServer <port>");
      System.exit(1);

    }

    int port = Integer.parseInt(args[0]);

    try (ServerSocket serverSocket = new ServerSocket(port)) {
      System.out.println("Server started on port " + port);
      Socket clientSocket = serverSocket.accept();
      System.out.println("New connection from " + clientSocket.getInetAddress());
      clientSocket.close();

    } catch (IOException e) {
      System.err.println("Could not start server: " + e.getMessage());
    }


  }


  
  
}