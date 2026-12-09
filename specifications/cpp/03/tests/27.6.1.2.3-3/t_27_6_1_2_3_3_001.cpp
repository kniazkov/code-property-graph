#include <sstream>

static std::ios& f(std::ios& io) {
    return io;
}

int main() {
    std::istringstream is("a");
    std::istream& r = (is >> f);
    return (&r == &is) ? 0 : 1;
}
