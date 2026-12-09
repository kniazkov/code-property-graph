#include <iomanip>
#include <sstream>

int main() {
    std::ostringstream os;
    os << std::setw(4) << 7;
    return (os.str() == "   7") ? 0 : 1;
}
