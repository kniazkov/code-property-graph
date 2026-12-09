#include <sstream>

int main() {
    std::istringstream is("abc");
    std::stringbuf sb;
    is >> &sb;
    return (sb.str() == "abc") ? 0 : 1;
}
