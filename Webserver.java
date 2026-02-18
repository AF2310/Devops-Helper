import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Webserver {
  private static final int THREAD_SIZE = 10;
  public static void main(String[] args){
    if (args.length != 1) {
      System.err.println(" java WebServer <port>");
      System.exit(1);

    }

    int port = Integer.parseInt(args[0]);
    ExecutorService threadPool = Executors.newFixedThreadPool(THREAD_SIZE);

    try (ServerSocket serverSocket = new ServerSocket(port)) {
      System.out.println("Server started on port " + port);
      while (true) {
        Socket clientSocket = serverSocket.accept();
        System.out.println("New connection from " + clientSocket.getInetAddress());
        threadPool.execute(new RequestHandler(clientSocket));

      }

    } catch (IOException e) {
      System.err.println("Could not start server: " + e.getMessage());
    } finally {
      threadPool.shutdown();
    }


  }

  private static class RequestHandler implements Runnable {
    private Socket clientSocket;

    public RequestHandler(Socket clientSocket) {
      this.clientSocket = clientSocket;
    }

    @Override
    public void run() {
      try (Socket socket = this.clientSocket) {
        System.out.println("Handling connection in thread");
      } catch (IOException e) {
        System.err.println("Error: " + e.getMessage());
      }
    }

  }


  
  
}