#include <sstream>

static std::ios& f(std::ios& io) {
    return io;
}

int main() {
    std::istringstream is("a");
    is >> f;
    return 0;
}
