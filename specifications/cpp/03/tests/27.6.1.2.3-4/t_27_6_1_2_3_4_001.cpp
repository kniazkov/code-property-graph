#include <sstream>

int main() {
    std::istringstream is("10");
    is >> std::hex;
    int n = 0;
    is >> n;
    return (n == 16) ? 0 : 1;
}
