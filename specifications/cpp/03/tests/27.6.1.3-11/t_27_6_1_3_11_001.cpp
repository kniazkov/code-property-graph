#include <sstream>

int main() {
    std::istringstream is("ab");
    char buf[8];
    std::istream& r = is.get(buf, 8);
    return (&r == &is) ? 0 : 1;
}
