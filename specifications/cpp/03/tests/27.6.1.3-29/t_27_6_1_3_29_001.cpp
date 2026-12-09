#include <sstream>

int main() {
    std::istringstream is("ab");
    char buf[2];
    std::istream& r = is.read(buf, 2);
    return (&r == &is) ? 0 : 1;
}
