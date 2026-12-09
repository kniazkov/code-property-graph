#include <sstream>

int main() {
    std::istringstream is("abc");
    is.get();
    std::streamsize before = is.gcount();
    is.tellg();
    return (is.gcount() == before) ? 0 : 1;
}
