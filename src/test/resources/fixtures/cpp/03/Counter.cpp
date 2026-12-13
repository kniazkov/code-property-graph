class Counter {
    int value;
public:
    Counter() : value(0) {}

    void add(int n) {
        if (n > 0)
            value += n;
    }

    int get() const { return value; }
};

int main() {
    Counter c;
    for (int i = -1; i <= 3; ++i)
        c.add(i);
    return c.get();
}
