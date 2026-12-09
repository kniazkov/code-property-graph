#include <sstream>

int main() {
    std::istringstream is("   x");
    std::istream::sentry s(is);
    return (static_cast<bool>(s) && is.peek() == 'x') ? 0 : 1;
}
