#include <sstream>

int main() {
    std::istringstream is("x");
    char c = 0;
    is >> c;
    return (c == 'x') ? 0 : 1;
}
