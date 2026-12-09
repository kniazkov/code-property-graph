#include <sstream>

int main() {
    std::istringstream is("42x");
    int n = 0;
    is >> n;
    char c = 0;
    is.get(c);
    return (n == 42 && c == 'x') ? 0 : 1;
}
