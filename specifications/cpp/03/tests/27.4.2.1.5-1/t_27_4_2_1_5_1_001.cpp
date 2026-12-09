#include <sstream>

int main() {
    std::istringstream is("abc");
    is.seekg(0, std::ios_base::end);
    std::streampos p = is.tellg();
    return (p == std::streampos(3)) ? 0 : 1;
}
