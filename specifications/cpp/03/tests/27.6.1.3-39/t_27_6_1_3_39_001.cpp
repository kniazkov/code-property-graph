#include <sstream>

int main() {
    std::istringstream is("abcd");
    std::istream& r = is.seekg(std::streampos(1));
    return (&r == &is) ? 0 : 1;
}
