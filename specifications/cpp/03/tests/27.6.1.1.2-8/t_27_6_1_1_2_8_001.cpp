#include <sstream>

int main() {
    std::istringstream is("x");
    std::istream::sentry s(is);
    bool ok = static_cast<bool>(s);
    return ok ? 0 : 1;
}
