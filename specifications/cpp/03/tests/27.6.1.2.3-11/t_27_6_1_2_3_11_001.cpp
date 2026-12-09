#include <sstream>

int main() {
    std::istringstream is("x");
    char c = 0;
    std::istream& r = (is >> c);
    return (&r == &is) ? 0 : 1;
}
