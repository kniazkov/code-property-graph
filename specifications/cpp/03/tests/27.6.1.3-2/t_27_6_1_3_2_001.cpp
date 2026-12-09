#include <sstream>

int main() {
    std::istringstream is("abc");
    char buf[2];
    is.read(buf, 2);
    return (is.gcount() == 2) ? 0 : 1;
}
