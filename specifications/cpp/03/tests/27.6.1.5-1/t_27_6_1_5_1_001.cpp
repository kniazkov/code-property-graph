#include <sstream>

int main() {
    std::stringstream ss;
    ss << "42";
    int n = 0;
    ss >> n;
    return (n == 42) ? 0 : 1;
}
