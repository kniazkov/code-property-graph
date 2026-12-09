#include <sstream>

int main() {
    std::istringstream a("x");
    std::istream::sentry sa(a);
    std::istringstream b("");
    b.setstate(std::ios_base::failbit);
    std::istream::sentry sb(b);
    return (static_cast<bool>(sa) && !static_cast<bool>(sb)) ? 0 : 1;
}
