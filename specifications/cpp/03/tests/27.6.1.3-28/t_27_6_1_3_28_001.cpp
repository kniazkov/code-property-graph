#include <sstream>

int main() {
    std::istringstream is("abcd");
    char buf[2];
    is.read(buf, 2);
    return (buf[0] == 'a' && buf[1] == 'b' && is.gcount() == 2) ? 0 : 1;
}
