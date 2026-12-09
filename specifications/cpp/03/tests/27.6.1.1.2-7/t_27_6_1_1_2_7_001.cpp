#include <sstream>

int main() {
    std::istringstream is("x");
    {
        std::istream::sentry s(is);
    }
    return 0;
}
