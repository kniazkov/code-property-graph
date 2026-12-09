#include <sstream>

int main() {
    std::istringstream is("hi");
    char buf[8];
    std::istream& r = (is >> buf);
    return (&r == &is) ? 0 : 1;
}
