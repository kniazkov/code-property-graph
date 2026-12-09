#include <sstream>

int main() {
    std::istringstream is("abc");
    std::istream& r = is.ignore(1);
    return (&r == &is) ? 0 : 1;
}
