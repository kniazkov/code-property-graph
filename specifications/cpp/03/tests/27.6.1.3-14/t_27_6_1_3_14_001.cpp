#include <sstream>

int main() {
    std::istringstream is("ab");
    std::stringbuf sb;
    std::istream& r = is.get(sb);
    return (&r == &is) ? 0 : 1;
}
