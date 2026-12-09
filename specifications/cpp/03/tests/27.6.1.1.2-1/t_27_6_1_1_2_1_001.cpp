#include <sstream>

int main() {
    std::istringstream is("x");
    std::istream::sentry s(is);
    return static_cast<bool>(s) ? 0 : 1;
}
