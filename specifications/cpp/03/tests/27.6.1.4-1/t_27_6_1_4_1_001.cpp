#include <sstream>

int main() {
    std::istringstream is("   x");
    is >> std::ws;
    return (is.peek() == 'x') ? 0 : 1;
}
