#include <sstream>

int main() {
    std::istringstream is("   x");
    std::istream& r = std::ws(is);
    return (&r == &is) ? 0 : 1;
}
