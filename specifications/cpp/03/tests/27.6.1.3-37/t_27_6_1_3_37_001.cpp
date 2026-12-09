#include <sstream>

int main() {
    std::istringstream is("abc");
    is.get();
    std::streampos p = is.tellg();
    return (p == std::streampos(1)) ? 0 : 1;
}
