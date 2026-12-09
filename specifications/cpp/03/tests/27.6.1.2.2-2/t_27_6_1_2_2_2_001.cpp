#include <sstream>

int main() {
    std::istringstream is("123");
    int n = 0;
    is >> n;
    return (n == 123) ? 0 : 1;
}
