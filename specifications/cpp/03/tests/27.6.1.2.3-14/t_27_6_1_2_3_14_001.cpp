#include <sstream>

int main() {
    std::istringstream is("abc");
    std::stringbuf sb;
    std::istream& r = (is >> &sb);
    return (&r == &is) ? 0 : 1;
}
