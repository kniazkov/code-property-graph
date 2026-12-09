#include <sstream>

int main() {
    std::istringstream is("abcd");
    char buf[2];
    std::streamsize n = is.readsome(buf, 2);
    return (n == 2 && buf[0] == 'a' && buf[1] == 'b') ? 0 : 1;
}
