#include <sstream>

int main() {
    std::istringstream is("abc");
    char buf[5];
    return (is.readsome(buf, 5) == 3) ? 0 : 1;
}
