#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream::sentry s(os);
    return static_cast<bool>(s) ? 0 : 1;
}
