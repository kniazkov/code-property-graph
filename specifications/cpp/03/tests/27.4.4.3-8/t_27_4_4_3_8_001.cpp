#include <sstream>

int main() {
    std::ostringstream os;
    bool a = os.eof();
    os.setstate(std::ios_base::eofbit);
    bool b = os.eof();
    return (!a && b) ? 0 : 1;
}
