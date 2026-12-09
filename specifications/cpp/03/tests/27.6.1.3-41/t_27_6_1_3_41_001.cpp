#include <sstream>

int main() {
    std::istringstream is("abcd");
    std::istream& r = is.seekg(1, std::ios_base::beg);
    return (&r == &is) ? 0 : 1;
}
