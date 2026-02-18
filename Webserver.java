import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WebServer {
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
      Socket socket = this.clientSocket;
      BufferedReader in = null;
      OutputStream out = null;
      try {
        in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        out = socket.getOutputStream();
        String requestLine = in.readLine();
        if (requestLine == null || requestLine.isEmpty()) {
          return;
        }

        System.out.println("Request: " + requestLine);
        String[] parts = requestLine.split(" ");

        if (parts.length != 3) {
          return;
        }

        String method = parts[0];

        if (!method.equals("GET")) {
          String statusLine = "HTTP/1.1 200 OK\r\n";
          String contentTypeHeader = "Content-Type: text/html\r\n";
          String responseBody = "<html><body><h1>Hello from server!</h1></body></html>";
          String contentLengthHeader = "Content-Length: " + responseBody.length() + "\r\n";
          String blankLine = "\r\n";
          String response = statusLine + contentTypeHeader + contentLengthHeader + blankLine + responseBody;
          out.write(response.getBytes());
          out.flush();
          System.out.println("fixed response");

          
        }

    



      
      } catch (IOException e) {
        System.err.println("Error: " + e.getMessage());
      } finally {
        try {
          if (in != null) in.close();
          
        } catch (IOException e) {
        }

        try {
          if (out != null) out.close();
          
        } catch (IOException e) {
        }

        try {
          if (socket != null && !socket.isClosed()) socket.close();
          
        } catch (IOException e) {
        }
    }

  }


  
  
}
}