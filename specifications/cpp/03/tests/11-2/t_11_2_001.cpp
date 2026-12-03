#include <cassert>

class Outer {
    static int value;
public:
    static int get() { return value; }
    int run() {
        struct Local {
            int read() { return Outer::value; }
        };
        Local l;
        return l.read();
    }
};
int Outer::value = 5;

int main() {
    Outer o;
    assert(o.run() == 5);
    assert(Outer::get() == 5);
    return 0;
}
