#include <sstream>

int main() {
    std::istringstream is("z");
    char c = 0;
    std::istream& r = is.get(c);
    return (&r == &is) ? 0 : 1;
}
