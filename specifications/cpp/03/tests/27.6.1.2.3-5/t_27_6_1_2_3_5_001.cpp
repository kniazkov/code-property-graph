#include <sstream>

int main() {
    std::istringstream is("10");
    std::istream& r = (is >> std::dec);
    return (&r == &is) ? 0 : 1;
}
