#include <sstream>

int main() {
    std::istringstream is("abc");
    return (is.str() == "abc") ? 0 : 1;
}
