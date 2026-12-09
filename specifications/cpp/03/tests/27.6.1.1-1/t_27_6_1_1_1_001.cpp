#include <sstream>

int main() {
    std::istringstream is("42");
    int n = 0;
    is >> n;
    return (n == 42) ? 0 : 1;
}
