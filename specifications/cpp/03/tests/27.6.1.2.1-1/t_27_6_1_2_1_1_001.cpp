#include <sstream>

int main() {
    std::istringstream is("42");
    int n = 0;
    std::istream& r = (is >> n);
    return (&r == &is && n == 42) ? 0 : 1;
}
