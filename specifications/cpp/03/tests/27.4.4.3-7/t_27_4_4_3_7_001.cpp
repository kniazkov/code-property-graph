#include <sstream>

int main() {
    std::ostringstream os;
    bool a = os.good();
    os.setstate(std::ios_base::eofbit);
    bool b = os.good();
    return (a && !b) ? 0 : 1;
}
