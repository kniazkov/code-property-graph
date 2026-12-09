#include <sstream>

static std::istream& f(std::istream& is) {
    return is;
}

int main() {
    std::istringstream is("a");
    std::istream& r = (is >> f);
    return (&r == &is) ? 0 : 1;
}
